"""Measures what a farmer really gets: photos go through the same code as the live server, "not sure" included.

One folder per right answer, named like the model's classes:
    <photos>/Tomato_late_blight/*.jpg      (disease; the part before the first _ is the crop the farmer chose)
    <photos>/aphids/*.jpg                  (pest)

Usage, from server/:
    python eval/evaluate.py disease <photos> [report.json]
    python eval/evaluate.py pest <photos> [report.json]

Only use photos no model was trained on, or the numbers mean nothing. Your own farm photos go in eval/field_photos/.
"""

import json
import sys
from collections import Counter
from io import BytesIO
from pathlib import Path

from PIL import Image, ImageOps

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.services.photo_gate import PhotoRejected  # noqa: E402

NOT_SURE = "(not sure)"
PHOTOS = {".jpg", ".jpeg", ".png", ".webp"}


def as_the_app_sends_it(path: Path) -> bytes:
    """The app turns the photo upright, shrinks it to 1024 px and saves it as JPEG 80."""
    image = ImageOps.exif_transpose(Image.open(path)).convert("RGB")
    image.thumbnail((1024, 1024))
    out = BytesIO()
    image.save(out, "JPEG", quality=80)
    return out.getvalue()


def metrics(pairs: list[tuple[str, str]], reasons: Counter | None = None) -> dict:
    """`pairs`: (right answer, given answer). NOT_SURE counts against recall, never against precision."""
    classes = sorted({want for want, _ in pairs} | {got for _, got in pairs if got != NOT_SURE})
    grid = Counter(pairs)
    answered = [(w, g) for w, g in pairs if g != NOT_SURE]
    right = sum(w == g for w, g in answered)
    per_class = {}
    for c in classes:
        hit, given, total = grid[(c, c)], sum(g == c for _, g in pairs), sum(w == c for w, _ in pairs)
        per_class[c] = {"photos": total, "precision": round(hit / given, 3) if given else None,
                        "recall": round(hit / total, 3) if total else None}
    return {
        "photos": len(pairs),
        "answered": len(answered),
        "answered_share": round(len(answered) / len(pairs), 3) if pairs else None,
        "accuracy_of_answers": round(right / len(answered), 3) if answered else None,
        "accuracy_of_all_photos": round(right / len(pairs), 3) if pairs else None,
        "healthy_or_sick_right": round(sum(("healthy" in w) == ("healthy" in g) for w, g in answered) / len(answered), 3) if answered else None,
        "why_not_answered": dict(reasons or {}),
        "per_class": per_class,
        "confusion": {w: {g: grid[(w, g)] for g in [*classes, NOT_SURE] if grid[(w, g)]} for w in classes},
    }


def ask_disease(photo: bytes, want: str) -> str:
    from app.services.disease_ai.disease_model import predict_disease

    return predict_disease(BytesIO(photo), want.split("_")[0])["top_predictions"][0]["class"].lower()


def ask_pest(photo: bytes, want: str) -> str:
    from app.services.pest_model import predict_pests

    top = predict_pests(photo)["top_detection"]
    return top["class_name"].lower() if top else "(no pest)"


def evaluate(kind: str, folder: Path) -> dict:
    ask = {"disease": ask_disease, "pest": ask_pest}[kind]
    pairs, reasons = [], Counter()
    for sub in sorted(p for p in folder.iterdir() if p.is_dir()):
        want = sub.name.replace("__", "_").lower()
        for path in sorted(p for p in sub.iterdir() if p.suffix.lower() in PHOTOS):
            try:
                got = ask(as_the_app_sends_it(path), want)
            except PhotoRejected as refused:
                got = NOT_SURE
                reasons[refused.code] += 1
                if want in [name.lower() for name in refused.possible]:
                    reasons["close_call with the right one in the list"] += 1
            pairs.append((want, got))
    return metrics(pairs, reasons)


def main() -> None:
    kind, folder = sys.argv[1], Path(sys.argv[2])
    report = evaluate(kind, folder)
    if not report["photos"]:
        sys.exit(f"No photos in {folder}. Make one folder per right answer, see the top of this file.")
    for key in ("photos", "answered", "answered_share", "accuracy_of_answers", "accuracy_of_all_photos", "healthy_or_sick_right", "why_not_answered"):
        print(f"{key:24} {report[key]}")
    print(f"\n{'class':50} photos  precision  recall")
    for name, row in report["per_class"].items():
        print(f"{name:50} {row['photos']:6}  {row['precision'] if row['precision'] is not None else '-':>9}  {row['recall'] if row['recall'] is not None else '-':>6}")
    print("\nMixed up most often (right answer -> given answer):")
    mixed = sorted(((n, w, g) for w, row in report["confusion"].items() for g, n in row.items() if g not in (w, NOT_SURE)), reverse=True)
    for n, w, g in mixed[:10]:
        print(f"{n:4}  {w} -> {g}")
    if len(sys.argv) > 3:
        Path(sys.argv[3]).write_text(json.dumps(report, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()

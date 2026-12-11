"""Trains the photo check that runs before the disease and pest models.

Those models can only choose from their own class list, so a screenshot used to
come back as "Tomato late blight" and a clean leaf as "pest detected". This
small classifier (MobileNetV3, ImageNet weights, fine-tuned) first says what the
photo shows: one of our crops, another plant, an insect pest, or none of these.

Writes models/photo_gate.onnx (RGB, 224x224, /255, NCHW -> softmax) and
models/photo_gate.json with its scores on sources it never trained on.

Usage (torch, pyarrow, onnx; uses the GPU if there is one):
    python training/train_photo_gate.py <gate_data_dir> <plantvillage_dir> <pest_yolo_dir> <soybean_dir>

The public sets in FILES are downloaded into <gate_data_dir> on the first run (~2.5 GB).
"""

import csv
import io
import json
import random
import socket
import sys
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np
import pyarrow.parquet as pq
import torch
from PIL import Image
from torch import nn
from torchvision.models import MobileNet_V3_Large_Weights, mobilenet_v3_large
from torchvision.transforms import v2

MODELS = Path(__file__).resolve().parents[1] / "models"
CLASSES = ["apple", "corn", "pepper", "potato", "soybean", "tomato", "wheat", "other_plant", "pest", "not_plant"]
IDX = {name: i for i, name in enumerate(CLASSES)}
DEVICE = "cuda" if torch.cuda.is_available() else "cpu"
CACHE = 256  # cached size; random crops of it become 224
# COCO / Caltech photos that show plants would teach "leaf = not a plant".
COCO_PLANTS = {46, 47, 49, 50, 51, 58, 75}  # banana, apple, orange, broccoli, carrot, potted plant, vase
CALTECH_SKIP = {"sunflower", "lotus", "water_lilly", "bonsai", "strawberry", "joshua_tree", "ant", "butterfly", "dragonfly", "mayfly", "tick", "scorpion"}
HUB = "https://huggingface.co/datasets/"
FILES = {
    "caltech101/all.parquet": "flwrlabs/caltech101/resolve/main/data/train-00000-of-00001.parquet",
    "uiscreenshots/all.parquet": "lmoroney/uiscreenshots/resolve/main/data/train-00000-of-00001.parquet",
    "rico/0.parquet": "bevaya/RICO-Screen2Words/resolve/main/data/val-00000-of-00002.parquet",
    "coco/0.parquet": "detection-datasets/coco/resolve/main/data/val-00000-of-00002-c4f2e391ee4aba11.parquet",
    "coco/1.parquet": "detection-datasets/coco/resolve/main/data/val-00001-of-00002-7af5414a3b178949.parquet",
    "plantdoc/0.parquet": "Project-AgML/plant_doc_classification/resolve/main/data/train-00000-of-00002.parquet",
    "plantdoc/1.parquet": "Project-AgML/plant_doc_classification/resolve/main/data/train-00001-of-00002.parquet",
    "wheat/1.parquet": "InriaXagriscienceFM/bread_wheat_wheat_leaf_ethiopia_stripe_rust_classification/resolve/main/data/train-00001-of-00003.parquet",
    "digigreen/annotations.csv": "DigiGreen/Crop_Disease_Images/resolve/main/annotations.csv",
} | {f"digigreen/images/{i:05d}.jpg": f"DigiGreen/Crop_Disease_Images/resolve/main/images/{i:05d}.jpg" for i in range(1, 990)}
DIGIGREEN = {"tomato": "tomato", "potato": "potato", "maize": "corn", "wheat": "wheat", "soybean": "soybean", "capsicum": "pepper"}
INSECT_WORDS = ("thrip", "mite", "aphid", "borer", "worm", "bug", "beetle", "fly", "hopper", "moth", "weevil", "jassid", "caterpillar", "psyllid", "insect", "miner", "maggot", "looper", "mealy")


def small(source) -> np.ndarray:
    image = Image.open(io.BytesIO(source) if isinstance(source, bytes) else source).convert("RGB")
    return np.asarray(image.resize((CACHE, CACHE)), dtype=np.uint8)


def download(gate: Path, files: dict[str, str] = FILES) -> None:
    socket.setdefaulttimeout(60)  # without it a stalled connection hangs forever instead of retrying

    def one(name: str) -> None:
        path = gate / name
        if path.exists():
            return
        path.parent.mkdir(parents=True, exist_ok=True)
        part = path.with_suffix(path.suffix + ".part")
        for attempt in range(6):
            try:
                urllib.request.urlretrieve(HUB + files[name], part)
                part.rename(path)
                return
            except OSError as error:
                last = error
                time.sleep(2 + 2 * attempt)
        raise RuntimeError(f"download failed: {name}") from last

    with ThreadPoolExecutor(8) as pool:
        list(pool.map(one, files))  # list(): re-raise the first failure


def label_names(path: Path, column: str) -> list[str]:
    return json.loads(pq.ParquetFile(path).schema_arrow.metadata[b"huggingface"])["info"]["features"][column]["names"]


def parquet_rows(path: Path, columns: list[str]):
    for part in pq.ParquetFile(path).iter_batches(batch_size=64, columns=columns):
        yield from part.to_pylist()


def plantdoc_class(label: str) -> str:
    label = label.lower()
    for key, name in (("apple", "apple"), ("corn", "corn"), ("maize", "corn"), ("bell", "pepper"), ("potato", "potato"), ("soy", "soybean"), ("tomato", "tomato")):
        if key in label:
            return name
    return "other_plant"


class Bag:
    """Images (uint8, CACHE px) with labels, per named source."""

    def __init__(self):
        self.x, self.y, self.source = [], [], []

    def add(self, source: str, raw, label: str) -> None:
        try:
            self.x.append(small(raw))
        except Exception:  # a few public files are broken
            return
        self.y.append(IDX[label])
        self.source.append(source)


def collect(gate: Path, plantvillage: Path, pests: Path, soybean: Path) -> tuple[Bag, Bag]:
    rng = random.Random(42)
    train, test = Bag(), Bag()

    for split, bag, per_class in (("prepared_dataset/train", train, 90), ("test_fixed", test, 20)):
        for folder in sorted(p for p in (plantvillage / split).iterdir() if p.is_dir()):
            crop = folder.name.split("__")[0].lower()
            files = sorted(p for p in folder.iterdir() if p.is_file())
            for path in rng.sample(files, min(per_class, len(files))):
                bag.add("plantvillage", path, crop)

    for split, bag, limit in (("train", train, 500), ("test", test, 272)):
        rows = list(parquet_rows(soybean / f"{split}-00000-of-00001.parquet", ["image"]))
        for row in rng.sample(rows, min(limit, len(rows))):
            bag.add("soybean", row["image"]["bytes"], "soybean")

    # Field photos: 1 in 4 is held out.
    for path in sorted((gate / "plantdoc").glob("*.parquet")):
        names = label_names(path, "label")
        for i, row in enumerate(parquet_rows(path, ["image", "label"])):
            (train if i % 4 else test).add("plantdoc", row["image"]["bytes"], plantdoc_class(names[row["label"]]))
    for i, row in enumerate(parquet_rows(gate / "wheat" / "1.parquet", ["image"])):
        (train if i % 4 else test).add("wheat", row["image"]["bytes"], "wheat")

    # Indian farmers' photos (Digital Green).
    with open(gate / "digigreen" / "annotations.csv", encoding="utf-8") as handle:
        for i, row in enumerate(csv.DictReader(handle)):
            path = gate / "digigreen" / row["image_file"]
            if not path.exists() or any(w in row["diagnosis"].lower() for w in INSECT_WORDS):
                continue  # may or may not show an insect: no clean label
            label = DIGIGREEN.get(row["crop"].strip().lower(), "other_plant")
            (test if i % 2 else train).add("digigreen", path, label)

    for split, bag, limit in (("train", train, 2200), ("test", test, 452)):
        files = sorted((pests / "images" / split).iterdir())
        for path in rng.sample(files, min(limit, len(files))):
            bag.add("pests", path, "pest")

    path = gate / "caltech101" / "all.parquet"
    names = label_names(path, "label")
    rows = [r for r in parquet_rows(path, ["image", "label"]) if names[r["label"]].lower() not in CALTECH_SKIP]
    for row in rng.sample(rows, 1500):
        train.add("caltech101", row["image"]["bytes"], "not_plant")
    # Everyday scenes: people, rooms, streets, food, animals.
    for part, bag, limit in (("0", train, 2500), ("1", test, 800)):
        rows = parquet_rows(gate / "coco" / f"{part}.parquet", ["image", "objects"])
        for row in [r for r in rows if not COCO_PLANTS & set(r["objects"]["category"])][:limit]:
            bag.add("coco", row["image"]["bytes"], "not_plant")
    for row in parquet_rows(gate / "uiscreenshots" / "all.parquet", ["image"]):
        train.add("uiscreenshots", row["image"]["bytes"], "not_plant")
    # App screenshots from a source never trained on.
    for row in rng.sample(list(parquet_rows(gate / "rico" / "0.parquet", ["image"])), 400):
        test.add("rico", row["image"]["bytes"], "not_plant")

    # Covered lens, blank wall, plain colour: nothing to see is "not a plant" too.
    for bag, count in ((train, 250), (test, 60)):
        for _ in range(count):
            base = np.random.default_rng(rng.randrange(2**32))
            image = np.ones((CACHE, CACHE, 3)) * base.integers(0, 256, 3) + base.normal(0, base.choice([0, 4, 25]), (CACHE, CACHE, 3))
            image *= np.linspace(base.uniform(0.6, 1), 1, CACHE)[:, None, None]
            buffer = io.BytesIO()
            Image.fromarray(image.clip(0, 255).astype(np.uint8)).save(buffer, "JPEG", quality=85)
            bag.add("blank", buffer.getvalue(), "not_plant")
    return train, test


def predict(model: nn.Module, x: list[np.ndarray]) -> np.ndarray:
    model.eval()
    out = []
    with torch.no_grad():
        for i in range(0, len(x), 64):
            batch = torch.from_numpy(np.stack(x[i:i + 64])).to(DEVICE).permute(0, 3, 1, 2).float() / 255
            out.append(model(nn.functional.interpolate(batch, 224, mode="bilinear", antialias=True)).cpu().numpy())
    return np.concatenate(out)


class Gate(nn.Module):
    """Takes RGB in 0..1 and returns class probabilities, so the server needs no extra maths."""

    def __init__(self):
        super().__init__()
        self.net = mobilenet_v3_large(weights=MobileNet_V3_Large_Weights.IMAGENET1K_V2)
        self.net.classifier[3] = nn.Linear(1280, len(CLASSES))
        self.register_buffer("mean", torch.tensor([0.485, 0.456, 0.406]).view(1, 3, 1, 1))
        self.register_buffer("std", torch.tensor([0.229, 0.224, 0.225]).view(1, 3, 1, 1))

    def logits(self, x):
        return self.net((x - self.mean) / self.std)

    def forward(self, x):
        return self.logits(x).softmax(1)


def report(p: np.ndarray, test: Bag) -> dict:
    y, source = np.array(test.y), np.array(test.source)
    plant = p[:, : IDX["pest"]].sum(1)
    pest = p[:, IDX["pest"]]
    is_plant, is_pest = y < IDX["pest"], y == IDX["pest"]
    print("\nplant score cut-off | real leaves rejected | non-plants let through | insects let through")
    for t in (0.3, 0.5, 0.7, 0.8, 0.9):
        print(f"  {t:.1f}  {np.mean(plant[is_plant] < t):7.1%}  {np.mean(plant[y == IDX['not_plant']] >= t):7.1%}  {np.mean(plant[is_pest] >= t):7.1%}")
    print("pest score cut-off | real pests rejected | clean leaves let through | other photos let through")
    for t in (0.3, 0.5, 0.7, 0.8, 0.9):
        print(f"  {t:.1f}  {np.mean(pest[is_pest] < t):7.1%}  {np.mean(pest[is_plant] >= t):7.1%}  {np.mean(pest[y == IDX['not_plant']] >= t):7.1%}")
    result = {}
    for name in sorted(set(source)):
        m = source == name
        right = np.where(is_plant[m], plant[m] >= 0.5, np.where(is_pest[m], pest[m] >= 0.5, (plant[m] < 0.5) & (pest[m] < 0.5)))
        result[name] = {"photos": int(m.sum()), "right_kind": round(float(right.mean()), 4)}
        crops = m & (y < IDX["other_plant"])
        if crops.any():
            result[name]["crop_right"] = round(float((p[crops][:, : IDX["pest"]].argmax(1) == y[crops]).mean()), 4)
    print(json.dumps(result, indent=1))
    return result


def main(gate: str, plantvillage: str, pests: str, soybean: str, epochs: int = 6) -> None:
    random.seed(42), np.random.seed(42), torch.manual_seed(42)
    download(Path(gate))
    train, test = collect(Path(gate), Path(plantvillage), Path(pests), Path(soybean))
    x, y = train.x, np.array(train.y)  # x stays a list: stacking it would need twice the memory
    print("train", {c: int((y == i).sum()) for i, c in enumerate(CLASSES)}, "| test photos", len(test.y), flush=True)

    model = Gate().to(DEVICE, memory_format=torch.channels_last)
    weight = torch.tensor((len(y) / np.maximum(np.bincount(y, minlength=len(CLASSES)), 1)) ** 0.5, dtype=torch.float32)
    loss_fn = nn.CrossEntropyLoss(weight=(weight / weight.mean()).to(DEVICE), label_smoothing=0.05)
    optimizer = torch.optim.AdamW(model.parameters(), lr=3e-4, weight_decay=0.02)
    batches = len(x) // 48
    schedule = torch.optim.lr_scheduler.OneCycleLR(optimizer, 6e-4, total_steps=epochs * batches)
    augment = v2.Compose([
        v2.RandomResizedCrop(224, scale=(0.35, 1.0), antialias=True), v2.RandomHorizontalFlip(), v2.RandomVerticalFlip(0.2),
        v2.ColorJitter(0.35, 0.35, 0.3, 0.05), v2.RandomApply([v2.GaussianBlur(5, (0.1, 2.5))], 0.25),
    ])
    scaler = torch.amp.GradScaler(DEVICE, enabled=DEVICE == "cuda")
    checkpoint = Path(gate) / "checkpoint.pt"  # an interrupted run carries on from its last epoch
    parts, start = {"model": model, "optimizer": optimizer, "schedule": schedule}, 0
    if checkpoint.exists():
        saved = torch.load(checkpoint, map_location=DEVICE)
        start = saved.pop("epoch")
        for name, state in saved.items():
            parts[name].load_state_dict(state)
    for epoch in range(start, epochs):
        model.train()
        order, total = np.random.permutation(len(x)), 0.0
        for b in range(batches):
            pick = order[b * 48:(b + 1) * 48]
            batch = torch.from_numpy(np.stack([x[i] for i in pick])).to(DEVICE).permute(0, 3, 1, 2).float() / 255
            batch = torch.cat([augment(part) for part in batch.split(6)]).contiguous(memory_format=torch.channels_last)  # one random crop per 6 photos
            with torch.autocast(DEVICE, enabled=DEVICE == "cuda"):
                loss = loss_fn(model.logits(batch), torch.from_numpy(y[pick]).to(DEVICE))
            optimizer.zero_grad()
            scaler.scale(loss).backward()
            scaler.step(optimizer)
            scaler.update()
            schedule.step()
            total += loss.item()
        print(f"epoch {epoch + 1}/{epochs} loss {total / batches:.3f}", flush=True)
        torch.save({name: part.state_dict() for name, part in parts.items()} | {"epoch": epoch + 1}, checkpoint)

    p = predict(model, test.x)
    scores = report(p, test)

    out = MODELS / "photo_gate.onnx"
    torch.onnx.export(model.cpu().eval(), torch.zeros(1, 3, 224, 224), out, input_names=["image"], output_names=["probabilities"], dynamo=False)
    import onnxruntime
    session = onnxruntime.InferenceSession(str(out), providers=["CPUExecutionProvider"])
    sample = nn.functional.interpolate(torch.from_numpy(np.stack(test.x[:32])).permute(0, 3, 1, 2).float() / 255, 224, mode="bilinear", antialias=True).numpy()
    diff = max(float(np.abs(session.run(None, {"image": s[None]})[0][0] - p[i]).max()) for i, s in enumerate(sample))
    print(f"ONNX vs torch max difference {diff:.1e}; {out.name} {out.stat().st_size / 1e6:.1f} MB")
    (MODELS / "photo_gate.json").write_text(json.dumps({"classes": CLASSES, "held_out": scores, "onnx_vs_torch_max_abs_diff": diff}, indent=2))
    checkpoint.unlink()


if __name__ == "__main__":
    main(*sys.argv[1:5])

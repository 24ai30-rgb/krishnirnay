"""Trains a 23-class leaf-disease model on lab AND field photos.

The first model learned from PlantVillage only (single leaves on a plain table).
On real field photos (PlantDoc) it named the right disease for 37 % of the leaves
it answered. This one also sees field photos: PlantDoc, plus HEALTHY and sick potato,
maize and tomato plants from three other sets. Without those healthy ones it learned
"field background = disease" and called 34 of 39 healthy potato and maize plants sick.

Writes a candidate <out>.onnx (RGB, 224x224, /255, NCHW -> softmax). It is compared
with the served model on held-out photos before it replaces anything.

Usage (torch, pyarrow, onnx; uses the GPU if there is one):
    python training/train_field_disease.py <gate_data_dir> <plantvillage_dir> <out.onnx>
"""

import io
import random
import sys
from collections import Counter
from pathlib import Path

import numpy as np
import torch
from PIL import Image
from torch import nn
from torchvision.transforms import v2

from train_photo_gate import DEVICE, Gate, download, label_names, parquet_rows, small

FIELD = {  # PlantDoc label -> PlantVillage folder
    "Apple Scab Leaf": "Apple__apple_scab", "Apple leaf": "Apple__healthy", "Apple rust leaf": "Apple__cedar_apple_rust",
    "Bell_pepper leaf": "Pepper__healthy", "Bell_pepper leaf spot": "Pepper__bacterial_spot",
    "Corn Gray leaf spot": "Corn__cercospora_leaf_spot_gray_leaf_spot", "Corn leaf blight": "Corn__northern_leaf_blight", "Corn rust leaf": "Corn__common_rust",
    "Potato leaf early blight": "Potato__early_blight", "Potato leaf late blight": "Potato__late_blight",
    "Tomato Early blight leaf": "Tomato__early_blight", "Tomato Septoria leaf spot": "Tomato__septoria_leaf_spot", "Tomato leaf": "Tomato__healthy",
    "Tomato leaf bacterial spot": "Tomato__bacterial_spot", "Tomato leaf late blight": "Tomato__late_blight", "Tomato leaf mosaic virus": "Tomato__tomato_mosaic_virus",
    "Tomato leaf yellow virus": "Tomato__tomato_yellow_leaf_curl_virus", "Tomato mold leaf": "Tomato__leaf_mold",
    "Tomato two spotted spider mites leaf": "Tomato__spider_mites_two-spotted_spider_mite",
}
# file -> (dataset, its label -> PlantVillage folder); other labels are skipped
MORE_FIELD = {
    "field/potato.parquet": ("Project-AgML/potato_leaf_disease_classification/resolve/main/data/train-00000-of-00002.parquet",
                             {"Healthy": "Potato__healthy", "Phytopthora": "Potato__late_blight"}),
    "field/maize.parquet": ("Project-AgML/maize_disease_classification/resolve/main/data/train-00007-of-00016.parquet", {"Healthy": "Corn__healthy"}),
    "field/tomato.parquet": ("InriaXagriscienceFM/ad_greenhouse_tomato_leaf_diseas_classification/resolve/main/data/train-00000-of-00001.parquet",
                             {"Healthy": "Tomato__healthy", "Bacterial Spot": "Tomato__bacterial_spot", "Early Blight": "Tomato__early_blight", "Mosaic Virus": "Tomato__tomato_mosaic_virus"}),
}
MORE_PER_CLASS = 200
LAB_PER_CLASS = 200
FIELD_REPEAT = 3  # so about 40 % of each epoch is field photos


def fingerprint(raw: bytes) -> int:
    """Difference hash: the same web photo at another size gets (almost) the same bits."""
    p = np.asarray(Image.open(io.BytesIO(raw)).convert("L").resize((9, 8)), dtype=int)
    return int("".join("1" if b else "0" for b in (p[:, 1:] > p[:, :-1]).ravel()), 2)


def main(gate: str, plantvillage: str, out: str, epochs: int = 12) -> None:
    random.seed(42), np.random.seed(42), torch.manual_seed(42)
    download(Path(gate))
    download(Path(gate), {name: url for name, (url, _) in MORE_FIELD.items()})
    folders = sorted(p for p in (Path(plantvillage) / "prepared_dataset/train").iterdir() if p.is_dir())
    names = [p.name for p in folders]
    x, y = [], []
    for k, folder in enumerate(folders):
        files = sorted(p for p in folder.iterdir() if p.is_file())
        for path in random.sample(files, min(LAB_PER_CLASS, len(files))):
            x.append(small(path)), y.append(k)
    lab = len(x)

    kept, held_out = [], []
    for path in sorted((Path(gate) / "plantdoc").glob("*.parquet")):
        labels = label_names(path, "label")
        for i, row in enumerate(parquet_rows(path, ["image", "label"])):
            raw = row["image"]["bytes"]
            if i % 4 == 0:  # the same held-out quarter as train_photo_gate.py
                held_out.append(fingerprint(raw))
            elif labels[row["label"]] in FIELD:
                kept.append((fingerprint(raw), small(raw), names.index(FIELD[labels[row["label"]]])))
    fresh = [(image, k) for f, image, k in kept if min((f ^ h).bit_count() for h in held_out) > 6]
    x += [image for image, _ in fresh]
    y += [k for _, k in fresh]
    for file, (_, wanted) in MORE_FIELD.items():
        labels, count = label_names(Path(gate) / file, "label"), Counter()
        for row in parquet_rows(Path(gate) / file, ["image", "label"]):
            label = labels[row["label"]]
            if label in wanted and count[label] < MORE_PER_CLASS:
                count[label] += 1
                x.append(small(row["image"]["bytes"])), y.append(names.index(wanted[label]))
        print(file, dict(count), flush=True)
    y = np.array(y)
    print(f"{lab} lab photos, {len(fresh)} field photos ({len(kept) - len(fresh)} dropped: copies of held-out ones)", flush=True)

    model = Gate()
    model.net.classifier[3] = nn.Linear(1280, len(names))
    model = model.to(DEVICE, memory_format=torch.channels_last)
    pool = np.concatenate([np.arange(lab), np.repeat(np.arange(lab, len(y)), FIELD_REPEAT)])
    weight = torch.tensor((len(pool) / np.bincount(y[pool], minlength=len(names))) ** 0.5, dtype=torch.float32)
    loss_fn = nn.CrossEntropyLoss(weight=(weight / weight.mean()).to(DEVICE), label_smoothing=0.1)
    optimizer = torch.optim.AdamW(model.parameters(), lr=3e-4, weight_decay=0.05)
    batches = len(pool) // 48
    schedule = torch.optim.lr_scheduler.OneCycleLR(optimizer, 8e-4, total_steps=epochs * batches)
    scaler = torch.amp.GradScaler(DEVICE, enabled=DEVICE == "cuda")
    augment = v2.Compose([
        v2.RandomResizedCrop(224, scale=(0.4, 1.0), antialias=True), v2.RandomHorizontalFlip(), v2.RandomVerticalFlip(), v2.RandomRotation(25),
        v2.ColorJitter(0.3, 0.3, 0.25, 0.04), v2.RandomApply([v2.GaussianBlur(5, (0.1, 2.0))], 0.2), v2.RandomErasing(0.25),
    ])
    for epoch in range(epochs):
        model.train()
        np.random.shuffle(pool)
        total = 0.0
        for b in range(batches):
            pick = pool[b * 48:(b + 1) * 48]
            batch = torch.from_numpy(np.stack([x[i] for i in pick])).to(DEVICE).permute(0, 3, 1, 2).float() / 255
            batch = torch.cat([augment(part) for part in batch.split(6)]).contiguous(memory_format=torch.channels_last)
            with torch.autocast(DEVICE, enabled=DEVICE == "cuda"):
                loss = loss_fn(model.logits(batch), torch.from_numpy(y[pick]).to(DEVICE))
            optimizer.zero_grad()
            scaler.scale(loss).backward()
            scaler.step(optimizer)
            scaler.update()
            schedule.step()
            total += loss.item()
        print(f"epoch {epoch + 1}/{epochs} loss {total / batches:.3f}", flush=True)
    torch.onnx.export(model.cpu().eval(), torch.zeros(1, 3, 224, 224), out, input_names=["image"], output_names=["probabilities"], dynamo=False)
    print("wrote", out)


if __name__ == "__main__":
    main(*sys.argv[1:4])

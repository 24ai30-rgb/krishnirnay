# How good are the models? Measured, not promised

Measured on 11 December 2026 with `server/eval/evaluate.py` (disease, pest) and `server/training/train_risk_model.py` (water). No photo below was used for training. Every photo went through the same code as the live server, so "not sure" answers are counted too.

## In short

| Photos | Photos tested | App gives a name | Name is right |
|---|---|---|---|
| Disease, laboratory photos (PlantVillage) | 1,500 | 95 % | **99.2 %** |
| Disease, field photos from the web (PlantDoc) | 434 | 51 % | **85.9 %** |
| Disease, photos from Indian farmers (Digital Green) | 89 | 15 % | **46 % (only 13 answers)** |
| Soybean disease, laboratory photos | 272 | 96 % | **96.9 %** |
| Pests (IP102, 10 kinds) | 452 | 93 % | **91.7 %** |

**The laboratory number is not what a farmer gets.** PlantVillage shows one leaf on a plain table. In a real field there are many leaves, shadows and soil. On photos from Indian farmers the app mostly says "not sure", and when it did name something it was right less than half of the time. That test is small (89 photos, 13 answers), so the true number could be better or worse, but nobody should spray because of this app alone. For this reason every result shows "Confirm before spraying" with NPSS and the 155261 helpline.

Also remember: the PlantDoc test photos come from the same web collection as some training photos (copies were removed). A new farm will be harder than this table.

## What the app does before it names a disease

1. The phone refuses photos that are too dark, blurry or small, with a tip for a better photo.
2. A photo check on the server refuses anything that is not a leaf (walls, screenshots, people), and a leaf that clearly belongs to another crop.
3. A crop without a model (cotton, rice, sugarcane and others) is never analysed. The farmer is sent to NPSS or 155261.
4. Only diseases of the farmer's own crop can be the answer.
5. Below 70 % confidence no disease is named. If two or three diseases together reach 70 %, they are shown as "may be one of these". They are not saved and the Decision Engine never sees them. On PlantDoc the right one was in that list for 75 of 81 photos (93 %), on the farmers' photos for 6 of 9.
6. Below 50 % confidence no pest is named. If an insect is visible but unknown, the app says so instead of "no pest".

### Where the photo limits come from

Good photos were blurred and darkened step by step, and the same photos were checked again.

| Limit on the phone | Why |
|---|---|
| Sharpness below 4 (variance of the Laplacian, photo shrunk to 256 px) | 99 % of 719 real photos score above 31. Photos blurred until the model fails score below 4. |
| Brightness below 20 of 255 | The darkest real photo scored 40. Near 10 most answers disappear. |
| Short side below 224 px | The model looks at 224 x 224 px. A smaller photo has less detail than it needs. |

## Disease model, per disease (PlantDoc field photos)

"Precision": when the app names it, how often it is right. "Recall": of all photos with this disease, how many were named right ("not sure" counts as missed).

| Disease | Photos | Precision | Recall |
|---|---|---|---|
| apple scab | 23 | 100 % | 52 % |
| apple cedar apple rust | 22 | 92 % | 55 % |
| apple healthy | 23 | 100 % | 91 % |
| corn cercospora leaf spot gray leaf spot | 17 | 55 % | 35 % |
| corn common rust | 29 | 100 % | 83 % |
| corn northern leaf blight | 48 | 88 % | 73 % |
| pepper bacterial spot | 17 | 100 % | 24 % |
| pepper healthy | 15 | 100 % | 40 % |
| potato early blight | 29 | 78 % | 24 % |
| potato late blight | 26 | 71 % | 19 % |
| tomato bacterial spot | 27 | 75 % | 11 % |
| tomato early blight | 22 | 50 % | 9 % |
| tomato healthy | 15 | 100 % | 40 % |
| tomato late blight | 28 | 75 % | 43 % |
| tomato leaf mold | 23 | 86 % | 26 % |
| tomato septoria leaf spot | 38 | 76 % | 42 % |
| tomato mosaic virus | 13 | 67 % | 15 % |
| tomato yellow leaf curl virus | 19 | 83 % | 53 % |

Most mixed up: maize grey leaf spot and maize northern leaf blight (8 times), tomato early blight called septoria (3 times).

Not in any field test: apple black rot, potato healthy, tomato target spot, tomato spider mites (PlantDoc has too few or none), all soybean and wheat diseases. Their field accuracy is unknown.

## Photos from Indian farmers (Digital Green)

89 photos: 76 "not sure" and 13 names, 6 right. Healthy maize was called northern leaf blight 6 times. This is the most important weakness of the model, and more Indian field photos are the fix (`server/training/` and `server/eval/field_photos/`).

## Soybean and wheat

Soybean: 272 laboratory photos, 96.9 % of the answers right. Wheat: 91.8 % of 61 test photos from Ethiopian fields right at training time, too few for a trustworthy number (see `server/app/services/disease_ai/wheat_disease_model.json`).

## Pest model

| Pest | Photos | Precision | Recall |
|---|---|---|---|
| aphids | 89 | 93 % | 88 % |
| army worm | 20 | 83 % | 75 % |
| beet army worm | 41 | 87 % | 80 % |
| corn borer | 53 | 90 % | 87 % |
| english grain aphid | 13 | 71 % | 38 % |
| flea beetle | 38 | 97 % | 97 % |
| mirid bug | 116 | 95 % | 88 % |
| tarnished plant bug | 30 | 85 % | 73 % |
| wireworm | 41 | 98 % | 95 % |
| yellow rice borer | 11 | 83 % | 91 % |

**Wrong names until 11 December 2026.** The photo labels count IP102's classes from 0, its name list counts from 1. So every pest was shown under its neighbour's name: aphids were called "army worm", maize borer was called "red spider". The model itself was right. The ten names are now corrected, checked against IP102's own list and the photos, and a test keeps them in order.

It knows these 10 pests only. Bollworm, whitefly, stem borer and many other Indian pests are **not** in the model. Grain aphid is weak (found in 38 % of its photos, often called plain aphids).

Detection quality (mAP50) on the same test set: 0.796.

## Water model ("second opinion", on the phone)

It repeats the rules of a public dataset. It never changes the decision.

Data: Kaggle `chaitanyagopidesi/smart-agriculture-dataset`, 16,411 rows, 16,283 after removing exact copies.

| Test | Accuracy | Macro F1 | Calibration error |
|---|---|---|---|
| 5-fold, stratified | 99.6 % | 0.987 | 0.019 |
| 5-fold, rows with the same weather kept together | 99.6 % | 0.989 | 0.020 |
| Crop, soil and stage combinations it never saw | 96.7 % | 0.907 | 0.008 |
| A crop it never saw | 88.8 % | 0.728 | 0.060 |

**Do not read 99.6 % as "right in the field".** The rows look made by a rule, not measured on farms (soil moisture counts 1, 2, 3 and so on, and every row below 25 °C says "no water" even at 1 % moisture). The model learned that rule very well, and that is all the number means. It says nothing for a crop outside its 5 crops.

Phone and server give the same answer: the phone's file is byte-for-byte the server's file, and 40 fixed test rows match within 0.0001.

## Run it yourself

```
cd server
python eval/evaluate.py disease <folder with one folder per disease>
python eval/evaluate.py pest <folder with one folder per pest>
```

The best next step for this project is to fill `server/eval/field_photos/` with 30 or more expert-checked photos per disease from local farms and run the first command.

## The same models on the phone (11 December 2026)

Without a server the app checks photos itself (`core/ml/PhonePhotoCheck.kt`), with the server's models at half file size
(`server/training/export_phone_models.py`). 240 held-out photos (120 PlantDoc leaves, 120 pests, seed 7), prepared like
the app does (1024 px, JPEG 80), went through both:

| Photos | Same answer | Largest difference in confidence |
|---|---|---|
| 120 leaves | 120 | 0.14 points |
| 120 pests | 120 | 0.18 points |

Run with the desktop build of the same ONNX Runtime version (1.19.2). Speed and memory on a real phone are not measured
yet. Three of the photos are in the unit tests (`PhonePhotoCheckTest`).

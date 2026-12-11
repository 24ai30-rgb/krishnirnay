# Your own field photos go here

Make one folder for each right answer and put the photos in it. Ask an expert (KVK, agriculture officer) for the right answer, do not guess.

```
field_photos/
  Tomato_late_blight/    photo1.jpg photo2.jpg ...
  Tomato_healthy/
  Soybean_rust/
```

Folder names must be the model's class names. They are listed in `server/app/services/disease_ai/disease_model.py`.

Then run, from `server/`:

```
python eval/evaluate.py disease eval/field_photos eval/report.json
```

Aim for 30 or more photos in each folder, from different farms and days. Photos here are not committed to git.

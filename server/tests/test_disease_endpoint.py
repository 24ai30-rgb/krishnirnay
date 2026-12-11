from io import BytesIO
from pathlib import Path

import pytest
from fastapi.testclient import TestClient
from PIL import Image, ImageDraw

from app.main import app

client = TestClient(app)
client.__enter__()  # trigger the lifespan startup handler so the disease model is loaded
API_KEY_HEADERS = {"X-API-Key": "dev-only-change-me"}


def _leaf(crop: str = "tomato") -> bytes:
    """A real leaf photo (credits in photos/README.md): anything else is turned away."""
    return (Path(__file__).parent / "photos" / f"{crop}.jpg").read_bytes()


def _not_a_leaf(kind: str) -> bytes:
    image = Image.new("RGB", (360, 640), {"green_wall": (40, 140, 40), "dark": (4, 4, 4)}.get(kind, "white"))
    if kind == "app_screen":
        draw = ImageDraw.Draw(image)
        draw.rectangle((0, 0, 360, 70), fill=(27, 94, 32))
        for i in range(6):
            draw.rounded_rectangle((16, 90 + 88 * i, 344, 166 + 88 * i), 12, fill=(232, 245, 233))
            draw.text((32, 118 + 88 * i), f"Soil moisture {30 + i} %", fill="black")
    buf = BytesIO()
    image.save(buf, format="JPEG")
    return buf.getvalue()


def test_predict_disease_returns_valid_response():
    files = {"image": ("leaf.jpg", _leaf(), "image/jpeg")}
    response = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files)
    assert response.status_code == 200
    body = response.json()
    assert body["status"] in {"HEALTHY", "DISEASE DETECTED"}
    assert 0.0 <= body["confidence"] <= 100.0
    assert len(body["top_predictions"]) == 3


def test_predict_disease_requires_api_key():
    files = {"image": ("leaf.jpg", b"fake-image-bytes", "image/jpeg")}
    response = client.post("/v1/predict/disease", files=files)
    assert response.status_code == 401


def test_predict_disease_rejects_wrong_api_key():
    files = {"image": ("leaf.jpg", b"fake-image-bytes", "image/jpeg")}
    response = client.post("/v1/predict/disease", headers={"X-API-Key": "wrong"}, files=files)
    assert response.status_code == 401


def test_predict_disease_rejects_wrong_content_type():
    files = {"image": ("notes.txt", b"not-an-image", "text/plain")}
    response = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files)
    assert response.status_code == 415


def test_predict_disease_rejects_empty_upload():
    files = {"image": ("leaf.jpg", b"", "image/jpeg")}
    response = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files)
    assert response.status_code == 400


def test_predict_disease_rejects_undecodable_image():
    files = {"image": ("leaf.jpg", b"fake-image-bytes-1234567890", "image/jpeg")}
    response = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files)
    assert response.status_code == 400


def test_predict_disease_rejects_oversized_upload():
    big = b"0" * (5 * 1024 * 1024 + 1)
    files = {"image": ("leaf.jpg", big, "image/jpeg")}
    response = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files)
    assert response.status_code == 413


def test_same_image_returns_same_result():
    files = {"image": ("leaf.jpg", _leaf(), "image/jpeg")}
    first = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files)
    second = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files)
    assert first.json()["prediction"] == second.json()["prediction"]


def test_a_soybean_farmers_photo_goes_to_the_soybean_model():
    files = {"image": ("leaf.jpg", _leaf("soybean"), "image/jpeg")}
    body = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files, data={"crop": "Soybean"}).json()

    assert body["model_version"] == "soybean-disease-v1"
    assert body["crop"] == "Soybean"
    assert all(p["class"].startswith("Soybean_") for p in body["top_predictions"])


def test_common_soybean_spellings_also_reach_the_soybean_model():
    files = {"image": ("leaf.jpg", _leaf("soybean"), "image/jpeg")}
    for crop in ("soyabean", "Soya Bean", "सोयाबीन"):
        body = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files, data={"crop": crop}).json()
        assert body["model_version"] == "soybean-disease-v1", crop


def test_a_wheat_farmers_photo_goes_to_the_wheat_model():
    files = {"image": ("leaf.jpg", _leaf("wheat"), "image/jpeg")}
    for crop in ("Wheat", "gehu", "गेहूं"):
        body = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files, data={"crop": crop}).json()
        assert body["model_version"] == "wheat-disease-v1", crop
        assert body["crop"] == "Wheat"
        assert all(p["class"].startswith("Wheat_") for p in body["top_predictions"])


def test_other_or_missing_crops_keep_the_original_23_class_model():
    files = {"image": ("leaf.jpg", _leaf(), "image/jpeg")}
    for data in ({}, {"crop": "Tomato"}, {"crop": "Rice"}):
        body = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files, data=data).json()
        assert body["model_version"] == "disease-v2"
        assert not body["crop"] == "Soybean"


def test_the_answer_is_always_about_the_crop_the_farmer_chose():
    files = {"image": ("leaf.jpg", _leaf("tomato"), "image/jpeg")}
    for crop in ("Apple", "Corn", "Pepper", "Potato", "Tomato", "Soybean", "Wheat"):
        response = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files, data={"crop": crop})
        if response.status_code == 422:  # "not sure" is fine for a wrong crop, another crop's disease is not
            assert crop != "Tomato"
            assert response.json()["detail"]["error"] == "unclear"
            continue
        body = response.json()
        assert body["crop"] == crop
        assert body["confidence"] >= 70
        assert all(p["class"].startswith(f"{crop}_") for p in body["top_predictions"])


def test_a_sick_tomato_leaf_is_not_called_a_healthy_soybean():
    files = {"image": ("leaf.jpg", _leaf("tomato"), "image/jpeg")}
    for crop in ("Soybean", "सोयाबीन", "Wheat", "Potato"):
        response = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files, data={"crop": crop})
        assert response.status_code == 422, crop
        assert response.json()["detail"]["error"] == "unclear"


@pytest.mark.parametrize("kind", ["green_wall", "dark", "white_page", "app_screen"])
def test_a_photo_without_a_leaf_never_gets_a_disease(kind):
    files = {"image": ("photo.jpg", _not_a_leaf(kind), "image/jpeg")}
    for data in ({}, {"crop": "Soybean"}, {"crop": "Tomato"}, {"crop": "Wheat"}):
        response = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files, data=data)
        assert response.status_code == 422, data
        assert response.json()["detail"]["error"] == "not_a_leaf"


@pytest.mark.parametrize("kind", ["green_wall", "dark", "white_page", "app_screen"])
def test_a_photo_without_plant_or_insect_never_gets_a_pest(kind):
    files = {"file": ("photo.jpg", _not_a_leaf(kind), "image/jpeg")}
    response = client.post("/v1/predict/pest", headers=API_KEY_HEADERS, files=files)
    assert response.status_code == 422
    assert response.json()["detail"]["error"] == "not_a_plant"


@pytest.mark.parametrize("crop", ["tomato", "soybean", "wheat"])
def test_a_leaf_without_an_insect_has_no_pest(crop):
    files = {"file": ("leaf.jpg", _leaf(crop), "image/jpeg")}
    body = client.post("/v1/predict/pest", headers=API_KEY_HEADERS, files=files).json()
    assert body["detected"] is False
    assert body["detections"] == []

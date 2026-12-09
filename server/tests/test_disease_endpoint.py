from io import BytesIO

from fastapi.testclient import TestClient
from PIL import Image

from app.main import app

client = TestClient(app)
client.__enter__()  # trigger the lifespan startup handler so the disease model is loaded
API_KEY_HEADERS = {"X-API-Key": "dev-only-change-me"}


def _leaf_jpeg(color=(40, 140, 40)) -> bytes:
    buf = BytesIO()
    Image.new("RGB", (64, 64), color).save(buf, format="JPEG")
    return buf.getvalue()


def test_predict_disease_returns_valid_response():
    files = {"image": ("leaf.jpg", _leaf_jpeg(), "image/jpeg")}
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
    files = {"image": ("leaf.jpg", _leaf_jpeg(), "image/jpeg")}
    first = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files)
    second = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files)
    assert first.json()["prediction"] == second.json()["prediction"]


def test_a_soybean_farmers_photo_goes_to_the_soybean_model():
    files = {"image": ("leaf.jpg", _leaf_jpeg(), "image/jpeg")}
    body = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files, data={"crop": "Soybean"}).json()

    assert body["model_version"] == "soybean-disease-v1"
    assert body["crop"] == "Soybean"
    assert all(p["class"].startswith("Soybean_") for p in body["top_predictions"])


def test_common_soybean_spellings_also_reach_the_soybean_model():
    files = {"image": ("leaf.jpg", _leaf_jpeg(), "image/jpeg")}
    for crop in ("soyabean", "Soya Bean", "सोयाबीन"):
        body = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files, data={"crop": crop}).json()
        assert body["model_version"] == "soybean-disease-v1", crop


def test_a_wheat_farmers_photo_goes_to_the_wheat_model():
    files = {"image": ("leaf.jpg", _leaf_jpeg(), "image/jpeg")}
    for crop in ("Wheat", "gehu", "गेहूं"):
        body = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files, data={"crop": crop}).json()
        assert body["model_version"] == "wheat-disease-v1", crop
        assert body["crop"] == "Wheat"
        assert all(p["class"].startswith("Wheat_") for p in body["top_predictions"])


def test_other_or_missing_crops_keep_the_original_23_class_model():
    files = {"image": ("leaf.jpg", _leaf_jpeg(), "image/jpeg")}
    for data in ({}, {"crop": "Tomato"}, {"crop": "Rice"}):
        body = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files, data=data).json()
        assert body["model_version"] == "disease-v1"
        assert not body["crop"] == "Soybean"

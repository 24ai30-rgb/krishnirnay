from io import BytesIO
from pathlib import Path

import numpy as np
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


def test_general_crops_or_no_crop_use_the_23_class_model():
    files = {"image": ("leaf.jpg", _leaf(), "image/jpeg")}
    for data in ({}, {"crop": "Tomato"}):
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


@pytest.mark.parametrize("crop", ["Rice", "Cotton", "कपास", "Sugarcane"])
def test_a_crop_without_a_model_never_gets_a_disease_name(crop):
    for photo in (_leaf("tomato"), _leaf("soybean")):
        response = client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files={"image": ("a.jpg", photo, "image/jpeg")}, data={"crop": crop})
        assert response.status_code == 422
        assert response.json()["detail"]["error"] == "crop_not_covered"
        assert response.json()["detail"]["possible"] == []


def _with_scores(monkeypatch, scores: dict[str, float]):
    """The disease model answers `scores`; everything before and after it is the real code."""
    from app.services.disease_ai import disease_model as dm

    answer = np.full(len(dm.CLASS_NAMES), 0.0, dtype=np.float32)
    for name, score in scores.items():
        answer[dm.CLASS_NAMES.index(name)] = score
    monkeypatch.setattr(dm, "_run_general", lambda image: answer)
    files = {"image": ("a.jpg", _leaf("tomato"), "image/jpeg")}
    return client.post("/v1/predict/disease", headers=API_KEY_HEADERS, files=files, data={"crop": "Tomato"})


def test_close_scores_give_a_short_list_and_not_a_result(monkeypatch):
    response = _with_scores(monkeypatch, {"Tomato_late_blight": 0.45, "Tomato_early_blight": 0.3, "Tomato_healthy": 0.1})
    assert response.status_code == 422
    assert response.json()["detail"]["error"] == "close_call"
    assert response.json()["detail"]["possible"] == ["Tomato_late_blight", "Tomato_early_blight"]


def test_scattered_scores_name_nothing_at_all(monkeypatch):
    response = _with_scores(monkeypatch, {"Tomato_late_blight": 0.3, "Tomato_early_blight": 0.2, "Tomato_healthy": 0.1})
    assert response.json()["detail"] == {**response.json()["detail"], "error": "unclear", "possible": []}


def test_a_sure_answer_is_still_given(monkeypatch):
    body = _with_scores(monkeypatch, {"Tomato_late_blight": 0.71, "Tomato_early_blight": 0.2}).json()
    assert body["prediction"] == "late_blight"


@pytest.mark.parametrize("insect, confidence, expected", [(0.9, 0.0, 422), (0.9, 0.4, 422), (0.2, 0.0, 200), (0.2, 0.6, 200)])
def test_a_guessed_pest_is_not_named(monkeypatch, insect, confidence, expected):
    from app.services import pest_model as pm

    raw = np.zeros((1, 4 + len(pm.CLASS_NAMES), 3), dtype=np.float32)
    raw[0, :4, 0] = [320, 320, 100, 100]
    raw[0, 4, 0] = confidence
    monkeypatch.setattr(pm, "pest_score", lambda image: insect)
    monkeypatch.setattr(pm, "_session", type("Fake", (), {"run": lambda self, *_: [raw]})())
    response = client.post("/v1/predict/pest", headers=API_KEY_HEADERS, files={"file": ("a.jpg", _leaf("tomato"), "image/jpeg")})
    assert response.status_code == expected
    if expected == 422:
        assert response.json()["detail"]["error"] == "unknown_pest"
    else:
        assert response.json()["detected"] is (confidence > 0)


def test_pests_have_their_own_names_and_not_the_neighbours():
    """The photo labels count IP102's classes from 0, its list counts from 1: aphids used to be called army worm."""
    from app.services.pest_model import CLASS_NAMES

    ip102_list = {5: "yellow_rice_borer", 17: "wireworm", 23: "corn_borer", 24: "army_worm", 25: "aphids", 28: "english_grain_aphid",
                  38: "flea_beetle", 40: "beet_army_worm", 48: "tarnished_plant_bug", 71: "mirid_bug"}  # its own numbering
    photo_labels = [24, 70, 4, 16, 22, 39, 37, 47, 27, 23]  # in the order the detector was trained on
    assert [CLASS_NAMES[i] for i in range(10)] == [ip102_list[label + 1] for label in photo_labels]

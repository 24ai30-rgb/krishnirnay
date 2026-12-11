import hashlib
import json
from pathlib import Path

from fastapi.testclient import TestClient

from app.config import get_settings
from app.main import app

client = TestClient(app)
client.__enter__()
API_KEY_HEADERS = {"X-API-Key": "dev-only-change-me"}


def test_pest_requires_image():
    response = client.post("/v1/predict/pest", headers=API_KEY_HEADERS)
    assert response.status_code == 422


def test_pest_requires_api_key():
    response = client.post("/v1/predict/pest")
    assert response.status_code == 401


def test_pest_rejects_undecodable_image():
    files = {"file": ("bug.jpg", b"not-really-a-jpeg", "image/jpeg")}
    response = client.post("/v1/predict/pest", headers=API_KEY_HEADERS, files=files)
    assert response.status_code == 400


def test_pest_rejects_oversized_upload():
    files = {"file": ("bug.jpg", b"0" * (5 * 1024 * 1024 + 1), "image/jpeg")}
    response = client.post("/v1/predict/pest", headers=API_KEY_HEADERS, files=files)
    assert response.status_code == 413


def test_risk_fusion_requires_body():
    response = client.post("/v1/predict/risk-fusion", headers=API_KEY_HEADERS)
    assert response.status_code == 422


def test_risk_fusion_requires_api_key():
    response = client.post("/v1/predict/risk-fusion")
    assert response.status_code == 401


RISK_META = json.loads(Path(get_settings().risk_model_path).with_suffix(".json").read_text(encoding="utf-8"))


def _ask(**changes):
    body = {"crop_ID": "Wheat", "soil_type": "Black Soil", "Seedling_Stage": "Germination", "MOI": 10, "temp": 34, "humidity": 60}
    return client.post("/v1/predict/risk-fusion", headers=API_KEY_HEADERS, json=body | changes)


def test_risk_model_gives_the_fixed_answers_the_phone_also_gives():
    for g in RISK_META["golden"]:
        answer = _ask(crop_ID=g["crop"], soil_type=g["soil"], Seedling_Stage=g["stage"], MOI=g["moisture"], temp=g["temperature"], humidity=g["humidity"]).json()
        for index, expected in enumerate(g["probabilities"]):
            assert abs(answer["probabilities"][str(index)] - expected) < 1e-4


def test_the_phone_and_the_server_ship_the_same_model_file():
    server_file = Path(get_settings().risk_model_path)
    phone_file = Path(__file__).resolve().parents[2] / "app/src/main/assets/models/risk_model.onnx"
    digest = hashlib.sha256(server_file.read_bytes()).hexdigest()
    assert digest == RISK_META["sha256"] == hashlib.sha256(phone_file.read_bytes()).hexdigest()


def test_risk_classes_are_named_and_not_a_low_to_high_scale():
    assert _ask(MOI=10).json()["meaning"] == "NEEDS_WATER"
    assert _ask(MOI=95).json()["meaning"] == "NO_WATER_NEEDED"


def test_risk_model_has_no_opinion_on_a_crop_it_never_saw():
    response = _ask(crop_ID="Cotton")
    assert response.status_code == 422
    assert response.json()["detail"]["error"] == "not_covered"

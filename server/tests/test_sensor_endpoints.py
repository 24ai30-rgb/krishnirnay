from fastapi.testclient import TestClient

from app.main import app

# No lifespan: these routes don't need it, and it would bind UDP 4210.
client = TestClient(app)


def test_soil_only_reading_is_accepted_and_served_with_nulls():
    # Soil-only ESP32 firmware (DHT11 disabled) sends null for the air sensors.
    payload = {"temperature": None, "humidity": None, "soil_moisture": 42.0}

    assert client.post("/api/sensor-data", json=payload).status_code == 200
    data = client.get("/api/latest-sensor").json()["data"]
    assert {k: data[k] for k in payload} == payload
    assert data["timestamp"].endswith("Z")  # when it arrived, so the app can tell live from old


def test_a_reading_older_than_30_s_is_no_longer_served_as_live(monkeypatch):
    from app import main

    client.post("/api/sensor-data", json={"temperature": None, "humidity": None, "soil_moisture": 42.0})
    monkeypatch.setattr(main, "_latest_sensor_at", main._latest_sensor_at - main.SENSOR_STALE_S - 1)

    assert client.get("/api/latest-sensor").json()["data"] is None


def test_reading_without_soil_moisture_is_still_rejected():
    response = client.post("/api/sensor-data", json={"temperature": 30.0, "humidity": 60.0})

    assert response.status_code == 422


def test_get_local_ip_prefers_matching_subnet_for_client(monkeypatch):
    from app import main

    monkeypatch.setattr(main, "_interface_ips", lambda: ["10.176.211.64", "10.177.208.148"])
    assert main.get_local_ip("10.177.208.27") == "10.177.208.148"
    assert main.get_local_ip("10.176.211.99") == "10.176.211.64"


def test_faulty_soil_sensor_keeps_the_air_values_and_shows_no_soil_number():
    sent = {"temperature": 28.5, "humidity": 73.0, "soil_moisture": None, "soil_raw": 4095}
    assert client.post("/api/sensor-data", json=sent).status_code == 200
    data = client.get("/api/latest-sensor").json()["data"]
    assert data["soil_moisture"] is None
    assert (data["temperature"], data["humidity"], data["soil_raw"]) == (28.5, 73.0, 4095)

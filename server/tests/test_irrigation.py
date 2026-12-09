import pytest
from fastapi.testclient import TestClient

from app.main import app
from app.routers import irrigation

client = TestClient(app)
API_KEY_HEADERS = {"X-API-Key": "dev-only-change-me"}


@pytest.fixture(autouse=True)
def clock(tmp_path, monkeypatch):
    monkeypatch.setattr(irrigation, "LOG_PATH", tmp_path / "events.jsonl")
    monkeypatch.setattr(irrigation, "_device", None)
    monkeypatch.setattr(irrigation, "_command", None)
    monkeypatch.setattr(irrigation, "_events", None)
    now = {"t": 1_000_000.0}
    monkeypatch.setattr(irrigation, "_now", lambda: now["t"])
    return now


def report(**overrides) -> str:
    """One ESP32 status report; returns the server's plain-text reply."""
    status = {
        "uptime_ms": 60_000, "mode": "MANUAL", "pump_on": False, "raw": 2400, "moisture_pct": 20.0,
        "calibrated": True, "cal_dry": 3000, "cal_wet": 1500, "dry_threshold": 30, "target_threshold": 60,
        "max_runtime_s": 10, "cooldown_s": 60,
    } | overrides
    response = client.post("/api/irrigation/device/status", json=status)
    assert response.status_code == 200
    return response.text


def send(**command):
    return client.post("/v1/irrigation/commands", json=command, headers=API_KEY_HEADERS)


def state() -> dict:
    return client.get("/v1/irrigation", headers=API_KEY_HEADERS).json()


def test_app_endpoints_require_the_api_key():
    assert client.get("/v1/irrigation").status_code == 401


def test_commands_are_refused_while_the_esp32_is_offline(clock):
    assert send(action="pump_on").status_code == 503  # never seen

    report()
    clock["t"] += irrigation.DEVICE_STALE_S + 1
    response = send(action="stop")

    assert response.status_code == 503
    assert "offline" in response.json()["detail"]["message"]
    assert state()["device"]["online"] is False


def test_pump_on_is_delivered_once_and_only_confirmed_by_the_esp32(clock):
    report()
    command = send(action="pump_on").json()
    assert command["state"] == "pending"

    reply = report()
    assert f"cmd_id={command['id']}\n" in reply and "action=pump_on\n" in reply
    assert state()["command"]["state"] == "pending"  # handed out is not the same as done

    clock["t"] += 1
    reply = report(pump_on=True, pump_reason="manual", pump_on_for_s=0.5, last_cmd_id=command["id"], last_cmd_result="ok")

    assert reply == ""  # never delivered twice
    current = state()
    assert current["command"]["state"] == "acked"
    assert current["device"]["pump_on"] is True
    assert current["events"][0]["message"] == "Pump ON (manual)"


def test_a_rejection_from_the_esp32_is_shown_as_rejected():
    report(mode="AUTO")
    command = send(action="pump_on").json()
    report(mode="AUTO")

    report(mode="AUTO", last_cmd_id=command["id"], last_cmd_result="rejected: switch to MANUAL first")

    current = state()
    assert current["command"]["state"] == "rejected"
    assert current["command"]["result"] == "rejected: switch to MANUAL first"
    assert current["events"][0]["warning"] is True


def test_an_unconfirmed_command_expires_instead_of_running_late(clock):
    report()
    send(action="pump_on")

    clock["t"] += irrigation.COMMAND_TTL_S + 1

    assert report() == ""
    assert state()["command"]["state"] == "expired"


def test_a_command_from_before_an_esp32_restart_is_dropped(clock):
    report(uptime_ms=600_000)
    send(action="pump_on")
    clock["t"] += 2

    assert report(uptime_ms=1_000, boot_reason="brownout") == ""

    current = state()
    assert current["command"]["state"] == "expired"
    assert any("restarted (brownout)" in event["message"] for event in current["events"])


def test_set_mode_and_set_config_are_sent_as_key_value_lines():
    report()
    send(action="set_config", dry_threshold=25, target_threshold=55.5, max_runtime_s=10, cooldown_s=30)
    assert report().endswith("dry=25\ntarget=55.5\nmax_runtime_s=10\ncooldown_s=30\n")

    send(action="set_mode", mode="AUTO")
    assert "mode=AUTO\n" in report()


@pytest.mark.parametrize(
    "command",
    [
        {"action": "set_config", "dry_threshold": 60, "target_threshold": 40, "max_runtime_s": 10, "cooldown_s": 30},
        {"action": "set_config", "dry_threshold": 30},
        {"action": "set_config", "dry_threshold": 30, "target_threshold": 60, "max_runtime_s": 0, "cooldown_s": 30},
        {"action": "set_mode"},
        {"action": "explode"},
    ],
)
def test_invalid_commands_are_rejected_before_reaching_the_esp32(command):
    report()
    assert send(**command).status_code == 422
    assert report() == ""


@pytest.mark.parametrize(
    ("moisture", "fault", "expected"),
    [(29.9, None, "DRY"), (30.0, None, "NEEDS WATER"), (60.0, None, "MOIST"), (None, None, None), (50.0, "stuck at 4095", None)],
)
def test_soil_status_follows_the_configured_thresholds(moisture, fault, expected):
    report(moisture_pct=moisture, sensor_fault=fault)
    assert state()["device"]["soil_status"] == expected


def test_runs_and_faults_are_logged_and_survive_a_server_restart(clock, monkeypatch):
    report()
    clock["t"] += 1
    report(pump_on=True, pump_reason="auto: soil dry", pump_on_for_s=0.4)
    clock["t"] += 3
    report(run_count=1, last_run_s=3.2, last_stop_reason="target moisture reached", last_on_ago_s=3.6)
    clock["t"] += 1
    report(run_count=1, sensor_fault="reading stuck at 4095", moisture_pct=None)

    monkeypatch.setattr(irrigation, "_events", None)  # as after a restart: reload from disk
    monkeypatch.setattr(irrigation, "_device", None)

    messages = [event["message"] for event in state()["events"]]
    assert messages == [
        "Sensor fault: reading stuck at 4095",
        "Pump OFF after 3.2 s - target moisture reached",
        "Pump ON (auto: soil dry)",
    ]
    assert state()["last_pump_on_at"] == pytest.approx(1_000_000.6)

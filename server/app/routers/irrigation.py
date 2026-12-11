"""Pump control for the ESP32 irrigation controller.

The ESP32 runs every irrigation and safety rule itself (auto mode, max
runtime, cooldown, sensor faults, pump OFF at boot) and keeps working when
this server or the app is unreachable. This server only:

* keeps the latest status the ESP32 reports (about once a second),
* hands the ESP32 at most one pending command in the reply to that report,
* marks the command confirmed/rejected from the ESP32's next report — the app
  shows the pump state the ESP32 reports, never the state it asked for,
* keeps a persistent log of what the ESP32 actually did.
"""

import json
import time
from collections import deque
from pathlib import Path
from typing import Literal

from fastapi import APIRouter, Depends, HTTPException
from fastapi.responses import PlainTextResponse
from pydantic import BaseModel, Field, model_validator

from app.core.security import verify_api_key

DEVICE_STALE_S = 5.0  # the ESP32 reports every ~1 s
COMMAND_TTL_S = 10.0  # an unconfirmed command is dropped, never delivered late
LOG_PATH = Path("data/irrigation_events.jsonl")
MAX_EVENTS = 50

# ESP32 -> server. No API key, same as /api/sensor-data (LAN-only device).
device_router = APIRouter(prefix="/api/irrigation", tags=["irrigation"])
# App -> server.
router = APIRouter(prefix="/v1/irrigation", tags=["irrigation"], dependencies=[Depends(verify_api_key)])


class DeviceStatus(BaseModel):
    uptime_ms: int
    boot_reason: str = ""
    mode: Literal["MANUAL", "AUTO"]
    pump_on: bool
    pump_reason: str | None = None
    pump_on_for_s: float = 0.0
    raw: int | None = None
    moisture_pct: float | None = None  # null until calibrated, or on a sensor fault
    sensor_fault: str | None = None
    calibrated: bool = False
    cal_dry: int | None = None
    cal_wet: int | None = None
    dry_threshold: float
    target_threshold: float
    max_runtime_s: int
    cooldown_s: int
    cooldown_left_s: int = 0
    run_count: int = 0
    last_run_s: float | None = None
    last_stop_reason: str | None = None
    last_on_ago_s: float | None = None
    last_cmd_id: str | None = None
    last_cmd_result: str | None = None
    rssi: int | None = None


class CommandRequest(BaseModel):
    action: Literal["pump_on", "pump_off", "stop", "set_mode", "set_config", "calibrate_dry", "calibrate_wet"]
    mode: Literal["MANUAL", "AUTO"] | None = None
    dry_threshold: float | None = Field(default=None, ge=0, le=100)
    target_threshold: float | None = Field(default=None, ge=0, le=100)
    max_runtime_s: int | None = Field(default=None, ge=1, le=14400)  # 4 h, a real field needs hours
    cooldown_s: int | None = Field(default=None, ge=0, le=3600)

    @model_validator(mode="after")
    def _check_fields(self):
        if self.action == "set_mode" and self.mode is None:
            raise ValueError("set_mode needs mode")
        if self.action == "set_config":
            if None in (self.dry_threshold, self.target_threshold, self.max_runtime_s, self.cooldown_s):
                raise ValueError("set_config needs dry_threshold, target_threshold, max_runtime_s and cooldown_s")
            if self.dry_threshold >= self.target_threshold:
                raise ValueError("dry_threshold must be lower than target_threshold")
        return self


# ponytail: single ESP32, in-memory state — key these by device id if a farm gets several controllers.
_device: dict | None = None
_command: dict | None = None
_events: deque | None = None


def _now() -> float:
    return time.time()


def _load_events() -> deque:
    global _events
    if _events is None:
        _events = deque(maxlen=MAX_EVENTS)
        if LOG_PATH.exists():
            for line in LOG_PATH.read_text(encoding="utf-8").splitlines()[-MAX_EVENTS:]:
                try:
                    _events.append(json.loads(line))
                except ValueError:
                    pass  # a line torn by a crash mid-write
    return _events


def _log(event_type: str, message: str, ts: float | None = None, warning: bool = False) -> None:
    event = {"ts": ts if ts is not None else _now(), "type": event_type, "message": message, "warning": warning}
    _load_events().append(event)
    LOG_PATH.parent.mkdir(parents=True, exist_ok=True)
    with LOG_PATH.open("a", encoding="utf-8") as log_file:
        log_file.write(json.dumps(event) + "\n")


def _seconds(value: float | None) -> str:
    return "?" if value is None else f"{value:.1f} s"


def _record_changes(prev: dict | None, cur: dict, now: float) -> None:
    if prev is None:
        return
    if cur["uptime_ms"] < prev["uptime_ms"]:
        _log("restart", f"ESP32 restarted ({cur['boot_reason'] or 'unknown reason'}) - pump is OFF after every restart", warning=True)
        return
    gap = now - prev["received_at"]
    if gap > DEVICE_STALE_S:
        _log("connection", f"ESP32 reconnected after {gap:.0f} s offline")
    if cur["mode"] != prev["mode"]:
        _log("mode", f"Mode changed to {cur['mode']}")
    if cur["pump_on"] and not prev["pump_on"]:
        _log("pump_on", f"Pump ON ({cur['pump_reason'] or 'unknown reason'})", ts=now - cur["pump_on_for_s"])
    finished = cur["run_count"] - prev["run_count"]
    if finished == 1 and prev["pump_on"] and not cur["pump_on"]:
        _log("pump_off", f"Pump OFF after {_seconds(cur['last_run_s'])} - {cur['last_stop_reason']}")
    elif finished > 0:
        _log(
            "pump_off",
            f"{finished} watering run(s) finished while the ESP32 was not reporting; "
            f"last ran {_seconds(cur['last_run_s'])} - {cur['last_stop_reason']}",
            warning=True,
        )
    if (prev["sensor_fault"] is None) != (cur["sensor_fault"] is None):
        if cur["sensor_fault"]:
            _log("fault", f"Sensor fault: {cur['sensor_fault']}", warning=True)
        else:
            _log("fault", "Sensor reading OK again")
    if any(cur[k] != prev[k] for k in ("dry_threshold", "target_threshold", "max_runtime_s", "cooldown_s")):
        _log(
            "settings",
            f"Settings: start below {cur['dry_threshold']:g}%, stop at {cur['target_threshold']:g}%, "
            f"max run {cur['max_runtime_s']} s, cooldown {cur['cooldown_s']} s",
        )
    if (cur["cal_dry"], cur["cal_wet"]) != (prev["cal_dry"], prev["cal_wet"]):
        _log("settings", f"Calibration saved: dry = {cur['cal_dry']}, wet = {cur['cal_wet']}")


def _settle_command(now: float, status: dict | None) -> None:
    """Moves a pending command to confirmed/rejected/expired. A command is
    never handed out after its TTL or across an ESP32 restart, so a pump
    request can't fire minutes later when a lost ESP32 comes back."""
    cmd = _command
    if cmd is None or cmd["state"] != "pending":
        return
    if status is not None and status["last_cmd_id"] == cmd["id"]:
        result = status["last_cmd_result"] or ""
        cmd["state"] = "acked" if result == "ok" else "rejected"
        cmd["result"] = result
        if cmd["state"] == "rejected":
            _log("command", f"ESP32 rejected '{cmd['action']}': {result}", warning=True)
        return
    booted_at = now - status["uptime_ms"] / 1000 if status is not None else None
    if now - cmd["created_at"] > COMMAND_TTL_S or (booted_at is not None and cmd["created_at"] < booted_at):
        cmd["state"] = "expired"
        _log("command", f"'{cmd['action']}' was not confirmed by the ESP32 within {COMMAND_TTL_S:.0f} s", warning=True)


def _public_command() -> dict | None:
    if _command is None:
        return None
    return {key: _command[key] for key in ("id", "action", "state", "result", "created_at")}


def _soil_status(device: dict) -> str | None:
    pct = device["moisture_pct"]
    if pct is None or device["sensor_fault"]:
        return None
    if pct < device["dry_threshold"]:
        return "DRY"
    if pct < device["target_threshold"]:
        return "NEEDS WATER"
    return "MOIST"


def _last_pump_on_at() -> float | None:
    if _device is not None and _device["last_on_ago_s"] is not None:
        return _device["received_at"] - _device["last_on_ago_s"]
    # After an ESP32 restart it no longer knows; the log still does.
    return max((e["ts"] for e in _load_events() if e["type"] == "pump_on"), default=None)


@device_router.post("/device/status", response_class=PlainTextResponse)
async def device_status(status: DeviceStatus) -> str:
    """Reply is plain `key=value` lines (no JSON library needed on the ESP32):
    empty when there is nothing to do, else `cmd_id`, `action` and its fields."""
    global _device
    now = _now()
    current = {**status.model_dump(), "received_at": now}
    _record_changes(_device, current, now)
    _device = current
    _settle_command(now, current)
    if _command is None or _command["state"] != "pending":
        return ""
    return "".join(f"{key}={value}\n" for key, value in _command["lines"].items())


@router.get("")
async def get_irrigation() -> dict:
    now = _now()
    _settle_command(now, None)
    device = None
    if _device is not None:
        age = now - _device["received_at"]
        device = {
            **_device,
            "online": age <= DEVICE_STALE_S,
            "last_seen_s": round(age, 1),
            "soil_status": _soil_status(_device),
        }
    # Ascending then reversed (not reverse=True) so same-second events stay newest-first.
    events = sorted(_load_events(), key=lambda e: e["ts"])[::-1]
    return {
        "device": device,
        "command": _public_command(),
        "last_pump_on_at": _last_pump_on_at(),
        "events": events[:30],
    }


@router.post("/commands", status_code=202)
async def send_command(request: CommandRequest) -> dict:
    global _command
    now = _now()
    if _device is None or now - _device["received_at"] > DEVICE_STALE_S:
        raise HTTPException(
            status_code=503,
            detail={
                "error": "esp32_offline",
                "message": "ESP32 is offline, so the command was not sent. Check its power and Wi-Fi. "
                "If the pump is running, press the BOOT button on the ESP32 or unplug the pump supply.",
            },
        )
    previous_id = int(_command["id"]) if _command else 0
    command_id = str(max(int(now * 1000), previous_id + 1))
    lines = {"cmd_id": command_id, "action": request.action}
    if request.action == "set_mode":
        lines["mode"] = request.mode
    if request.action == "set_config":
        lines.update(
            dry=f"{request.dry_threshold:g}",
            target=f"{request.target_threshold:g}",
            max_runtime_s=request.max_runtime_s,
            cooldown_s=request.cooldown_s,
        )
    # Latest request wins: the ESP32 only ever needs the user's newest intent.
    _command = {"id": command_id, "action": request.action, "created_at": now, "state": "pending", "result": None, "lines": lines}
    return _public_command()

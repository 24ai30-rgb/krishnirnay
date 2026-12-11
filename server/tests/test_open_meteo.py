"""Open-Meteo fallback: no real network, answers shaped like https://open-meteo.com/en/docs."""

import asyncio
from unittest.mock import AsyncMock

import pytest

from app.config import get_settings
from app.services import open_meteo
from app.services.weather_provider import WeatherProviderError, get_weather


def _raw():
    return {
        "current": {"time": "2026-12-11T14:15", "temperature_2m": 31.8, "apparent_temperature": 32.3,
                    "relative_humidity_2m": 35, "precipitation": 0.0, "weather_code": 0, "cloud_cover": 0,
                    "pressure_msl": 1012.0, "wind_speed_10m": 5.4, "wind_direction_10m": 220},
        "hourly": {"time": ["2026-12-11T14:00", "2026-12-11T15:00"], "relative_humidity_2m": [35, 80],
                   "precipitation_probability": [0, 70], "precipitation": [0.0, 3.0], "weather_code": [0, 95],
                   "wind_speed_10m": [5.4, 22.0]},
        "daily": {"time": ["2026-12-09", "2026-12-10", "2026-12-11", "2026-12-12"],
                  "weather_code": [0, 61, 0, 95], "temperature_2m_max": [32.2, None, 31.8, 31.6],
                  "temperature_2m_min": [20.0, 20.8, 21.2, 21.4], "precipitation_sum": [4.5, 0.0, 0.0, 9.0],
                  "precipitation_probability_max": [None, None, 5, 80]},
    }


@pytest.fixture
def api(monkeypatch):
    calls = []

    async def fake(url, params):
        calls.append((url, params))
        if url == open_meteo.GEOCODE_URL:
            return {"results": [
                {"name": "Nāgpur", "admin1": "Haryana", "latitude": 29.6, "longitude": 75.4},
                {"name": "Nagpur", "admin1": "Maharashtra", "latitude": 21.14631, "longitude": 79.08491},
            ]}
        return _raw()

    monkeypatch.setattr(open_meteo, "_get_json", fake)
    monkeypatch.setattr(get_settings(), "weather_api_key", "")
    return calls


def test_live_weather_without_any_key(api):
    result = asyncio.run(get_weather(state="Maharashtra", district="Nagpur"))
    assert result["source"] == "open-meteo.com"
    assert result["location_label"] == "Nagpur, Maharashtra"  # not the Nagpur in Haryana
    assert (result["current_temp_c"], result["condition"], result["wind_direction"]) == (31.8, "SUNNY", "SW")
    assert [d["condition"] for d in result["daily"]] == ["SUNNY", "STORM"]
    assert result["rain_chance_pct"] == 5


def test_past_days_are_finished_days_only_and_gaps_are_not_filled(api):
    result = asyncio.run(get_weather(state="", latitude=21.14631, longitude=79.08491))
    assert result["recent_days"] == [{"date": "2026-12-09", "high_c": 32.2, "low_c": 20.0, "rainfall_mm": 4.5}]


def test_next_hours_carry_wind_rain_and_storm(api):
    hours = asyncio.run(open_meteo.fetch(21.1, 79.1, "x"))["next_hours"]
    assert [h["storm"] for h in hours] == [False, True]
    assert (hours[1]["wind_kph"], hours[1]["rain_chance_pct"]) == (22.0, 70)


def test_only_a_rounded_location_leaves_the_server(api):
    asyncio.run(get_weather(state="", latitude=21.146312, longitude=79.084913))
    _, params = api[0]
    assert (params["latitude"], params["longitude"]) == (21.15, 79.08)


def test_both_providers_failing_is_an_honest_error(monkeypatch):
    monkeypatch.setattr(get_settings(), "weather_api_key", "")
    monkeypatch.setattr(open_meteo, "_get_json", AsyncMock(side_effect=open_meteo.OpenMeteoError("no internet")))
    with pytest.raises(WeatherProviderError, match="no internet"):
        asyncio.run(get_weather(state="Maharashtra"))


def test_a_broken_answer_is_an_error_not_a_reading(monkeypatch):
    monkeypatch.setattr(open_meteo, "_get_json", AsyncMock(return_value={"current": {}}))
    with pytest.raises(open_meteo.OpenMeteoError, match="Malformed"):
        asyncio.run(open_meteo.fetch(21.0, 79.0, "x"))

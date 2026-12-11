"""Open-Meteo (https://open-meteo.com): free, no key. Two jobs:

1. The whole weather answer when WeatherAPI.com has no key or fails.
2. In every answer: the last 30 finished days (the app's no-sensor water balance needs real past rain and
   temperature) and the next 24 hours (spray window and storm warning).

Coordinates are rounded to 2 decimals (about 1 km) before they leave this server: weather needs no more than that.
"""

from datetime import date

import httpx

FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
GEOCODE_URL = "https://geocoding-api.open-meteo.com/v1/search"
PAST_DAYS = 30

_COMPASS = ["N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"]


class OpenMeteoError(Exception):
    pass


def condition_for(code: int) -> str:
    """WMO weather codes as listed on https://open-meteo.com/en/docs."""
    if code == 0:
        return "SUNNY"
    if code in (1, 2):
        return "PARTLY_CLOUDY"
    if code in (95, 96, 99):
        return "STORM"
    if 51 <= code <= 86:
        return "RAIN"
    return "CLOUDY"


async def _get_json(url: str, params: dict) -> dict:
    try:
        async with httpx.AsyncClient(timeout=10.0) as client:
            response = await client.get(url, params=params)
            response.raise_for_status()
            return response.json()
    except (httpx.HTTPError, ValueError) as exc:
        raise OpenMeteoError(f"Open-Meteo request failed: {type(exc).__name__}") from exc


async def find_place(name: str, state: str) -> dict | None:
    """The place called `name` inside `state` (or the state itself); None when there is no such place."""
    found = await _get_json(GEOCODE_URL, {"name": name, "count": 10, "countryCode": "IN", "language": "en"})
    wanted = state.strip().lower()
    return next((p for p in found.get("results") or []
                 if not wanted or wanted in ((p.get("admin1") or "").lower(), (p.get("name") or "").lower())), None)


async def locate(state: str, district: str | None) -> tuple[float, float, str]:
    """Coordinates of the farmer's district, or of the state when the district isn't found inside it."""
    for name in filter(None, [(district or "").strip(), state.strip()]):
        p = await find_place(name, state)
        if p:
            label = ", ".join(x for x in (p.get("name"), p.get("admin1")) if x)
            return p["latitude"], p["longitude"], label
    raise OpenMeteoError("Open-Meteo found no matching place")


async def fetch(latitude: float, longitude: float, location_label: str) -> dict:
    raw = await _get_json(FORECAST_URL, {
        "latitude": round(latitude, 2),
        "longitude": round(longitude, 2),
        "current": "temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,weather_code,"
                   "cloud_cover,pressure_msl,wind_speed_10m,wind_direction_10m",
        "hourly": "relative_humidity_2m,precipitation_probability,precipitation,weather_code,wind_speed_10m",
        "daily": "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max",
        "timezone": "auto",
        "past_days": PAST_DAYS,
        "forecast_days": 7,
        "forecast_hours": 24,
        "past_hours": 0,
    })
    try:
        return _to_response(raw, location_label, latitude, longitude)
    except (KeyError, IndexError, TypeError, ValueError) as exc:
        raise OpenMeteoError(f"Malformed Open-Meteo response: {exc}") from exc


def _to_response(raw: dict, location_label: str, latitude: float, longitude: float) -> dict:
    now, daily, hourly = raw["current"], raw["daily"], raw["hourly"]
    today = date.fromisoformat(now["time"][:10])

    recent, upcoming = [], []
    for i, day_text in enumerate(daily["time"]):
        day = date.fromisoformat(day_text)
        high, low, rain = (daily[k][i] for k in ("temperature_2m_max", "temperature_2m_min", "precipitation_sum"))
        if high is None or low is None or rain is None:
            continue  # a gap stays a gap
        if day < today:
            recent.append({"date": day_text, "high_c": high, "low_c": low, "rainfall_mm": rain})
        else:
            upcoming.append({
                "day_label": day.strftime("%a"),
                "condition": condition_for(daily["weather_code"][i]),
                "high_c": high,
                "low_c": low,
                "rain_chance_pct": daily["precipitation_probability_max"][i],
                "rainfall_mm": rain,
            })

    hours = [{
        "time": t,
        "wind_kph": hourly["wind_speed_10m"][i],
        "humidity_pct": hourly["relative_humidity_2m"][i],
        "rain_chance_pct": hourly["precipitation_probability"][i],
        "rainfall_mm": hourly["precipitation"][i],
        "storm": condition_for(hourly["weather_code"][i]) == "STORM",
    } for i, t in enumerate(hourly["time"]) if hourly["wind_speed_10m"][i] is not None
        and hourly["relative_humidity_2m"][i] is not None and hourly["weather_code"][i] is not None]

    direction = now.get("wind_direction_10m")
    return {
        "location_label": location_label,
        "current_temp_c": now["temperature_2m"],
        "feelslike_c": now.get("apparent_temperature"),
        "condition": condition_for(now["weather_code"]),
        "condition_code": now["weather_code"],
        "wind_kph": now["wind_speed_10m"],
        "wind_direction": _COMPASS[round(direction / 22.5) % 16] if direction is not None else None,
        "humidity_pct": now["relative_humidity_2m"],
        "cloud_pct": now.get("cloud_cover"),
        "pressure_mb": now.get("pressure_msl"),
        "rain_chance_pct": (upcoming[0]["rain_chance_pct"] if upcoming else None) or 0,
        "rainfall_mm": now.get("precipitation"),
        "daily": upcoming,
        "recent_days": recent,
        "next_hours": hours,
        "latitude": round(latitude, 2),
        "source": "open-meteo.com",
    }

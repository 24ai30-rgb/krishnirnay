"""Remembers mandi prices day by day, because the government feed only ever shows the latest day.

One SQLite file (data/market_prices.db, never committed). Every price in it came from the feed on that date;
a day nobody could fetch stays missing. Also keeps the district centres used for distances.

ponytail: lives on this server's disk. On a host without a permanent disk (Render free) it starts empty after
every deploy; the phone keeps its own copy of what it has seen.
"""

import asyncio
import math
import sqlite3
from contextlib import closing
from datetime import date, datetime, timedelta, timezone
from pathlib import Path

from app.services.open_meteo import OpenMeteoError, find_place

DB_PATH = Path("data/market_prices.db")
KEEP_DAYS = 35

_SCHEMA = """
CREATE TABLE IF NOT EXISTS prices(commodity TEXT, state TEXT, district TEXT, market TEXT, variety TEXT, day TEXT,
    modal REAL, PRIMARY KEY(commodity, state, market, variety, day));
CREATE TABLE IF NOT EXISTS asked(commodity TEXT, state TEXT, asked_at TEXT, fetched_at TEXT, PRIMARY KEY(commodity, state));
CREATE TABLE IF NOT EXISTS places(state TEXT, district TEXT, lat REAL, lon REAL, PRIMARY KEY(state, district));
"""


def _open() -> sqlite3.Connection:
    DB_PATH.parent.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(DB_PATH)
    db.executescript(_SCHEMA)
    return db


def _iso(arrival_date: str | None) -> str | None:
    try:
        return datetime.strptime(arrival_date or "", "%d/%m/%Y").date().isoformat()
    except ValueError:
        return None


def _now() -> datetime:
    return datetime.now(timezone.utc)


def save(commodity: str, state: str | None, mandis: list[dict], asked: bool = True) -> None:
    """`asked`: a farmer wanted this, as opposed to the daily refresh."""
    rows = [(commodity, m["state"], m["district"], m["market"], m["variety"] or "", _iso(m["arrival_date"]), m["modal_price"])
            for m in mandis if _iso(m["arrival_date"]) and m["modal_price"] is not None]
    now = _now().isoformat()
    with closing(_open()) as db, db:
        db.executemany("INSERT OR REPLACE INTO prices VALUES(?,?,?,?,?,?,?)", rows)
        db.execute("INSERT INTO asked VALUES(?,?,?,?) ON CONFLICT(commodity, state) DO UPDATE SET fetched_at=excluded.fetched_at"
                   + (", asked_at=excluded.asked_at" if asked else ""), (commodity, state or "", now, now))
        db.execute("DELETE FROM prices WHERE day < ?", ((date.today() - timedelta(days=KEEP_DAYS)).isoformat(),))


def load(commodity: str, markets: list[str]) -> list[dict]:
    if not markets:
        return []
    marks = ",".join("?" * len(markets))
    with closing(_open()) as db:
        rows = db.execute(f"SELECT market, variety, day, modal FROM prices WHERE commodity=? AND market IN ({marks}) ORDER BY day",
                          (commodity, *markets)).fetchall()
    return [{"market": m, "variety": v or None, "date": d, "modal_price": p} for m, v, d, p in rows]


def due_for_refresh() -> list[tuple[str, str]]:
    """What farmers looked at in the last 30 days and nobody has fetched for 20 hours."""
    with closing(_open()) as db:
        return db.execute("SELECT commodity, state FROM asked WHERE asked_at > ? AND fetched_at < ?",
                          ((_now() - timedelta(days=30)).isoformat(), (_now() - timedelta(hours=20)).isoformat())).fetchall()


async def keep_daily(fetch) -> None:
    """Runs as long as the server does, so a price is stored for a day even if no farmer opens the app."""
    while True:
        try:
            for commodity, state in due_for_refresh():
                await fetch(commodity, state or None)
        except Exception as exc:  # noqa: BLE001 — a bad day must not stop tomorrow's snapshot
            print(f"Daily price snapshot skipped: {type(exc).__name__}")
        await asyncio.sleep(3 * 3600)


async def _centre(state: str, district: str) -> tuple[float, float] | None:
    key = (state.strip().lower(), district.strip().lower())
    if not all(key):
        return None
    with closing(_open()) as db:
        known = db.execute("SELECT lat, lon FROM places WHERE state=? AND district=?", key).fetchone()
    if known is None:
        try:
            found = await find_place(district.strip(), state)
        except OpenMeteoError:
            return None  # not stored: try again next time
        known = (found["latitude"], found["longitude"]) if found else (None, None)
        with closing(_open()) as db, db:
            db.execute("INSERT OR REPLACE INTO places VALUES(?,?,?,?)", (*key, *known))
    return known if known[0] is not None else None


def km_between(a: tuple[float, float], b: tuple[float, float]) -> float:
    """Straight line (haversine). The road is longer, so the app says "about"."""
    (lat1, lon1), (lat2, lon2) = (tuple(math.radians(x) for x in p) for p in (a, b))
    h = math.sin((lat2 - lat1) / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin((lon2 - lon1) / 2) ** 2
    return 2 * 6371 * math.asin(math.sqrt(h))


async def add_distances(mandis: list[dict], state: str | None, district: str | None) -> None:
    """District centre to district centre: the feed has no exact mandi position. Unknown stays None."""
    for m in mandis:
        m["distance_km"] = None
    home = await _centre(state or "", district or "")
    if home is None:
        return
    places = sorted({(m["state"], m["district"]) for m in mandis})
    centres = dict(zip(places, await asyncio.gather(*(_centre(*p) for p in places))))
    for m in mandis:
        there = centres[(m["state"], m["district"])]
        if there:
            m["distance_km"] = round(km_between(home, there))

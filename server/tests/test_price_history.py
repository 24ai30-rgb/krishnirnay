import asyncio
from datetime import date, timedelta

from app.services import open_meteo, price_history


def _mandi(market="Nagpur", district="Nagpur", days_ago=0, price=7000.0, variety="H-4"):
    day = date.today() - timedelta(days=days_ago)
    return {"market": market, "district": district, "state": "Maharashtra", "variety": variety,
            "arrival_date": day.strftime("%d/%m/%Y"), "modal_price": price}


def test_each_day_is_kept_once_and_old_days_are_dropped():
    for days_ago, price in ((40, 1.0), (7, 6600.0), (0, 6900.0), (0, 7000.0)):  # the feed corrected today's price
        price_history.save("Cotton", "Maharashtra", [_mandi(days_ago=days_ago, price=price)])
    stored = price_history.load("Cotton", ["Nagpur"])
    assert [p["modal_price"] for p in stored] == [6600.0, 7000.0]
    assert stored[0]["date"] == (date.today() - timedelta(days=7)).isoformat()
    assert price_history.load("Onion", ["Nagpur"]) == []


def test_a_price_without_a_date_or_amount_is_not_stored():
    undated = {**_mandi(), "arrival_date": None}
    price_history.save("Cotton", "Maharashtra", [undated, _mandi(price=None)])
    assert price_history.load("Cotton", ["Nagpur"]) == []


def test_only_crops_farmers_asked_for_are_refreshed_and_only_once_a_day(monkeypatch):
    real_now = price_history._now()
    monkeypatch.setattr(price_history, "_now", lambda: real_now - timedelta(days=2))
    price_history.save("Cotton", "Maharashtra", [_mandi()])
    monkeypatch.setattr(price_history, "_now", lambda: real_now)
    assert price_history.due_for_refresh() == [("Cotton", "Maharashtra")]
    price_history.save("Cotton", "Maharashtra", [_mandi()], asked=False)
    assert price_history.due_for_refresh() == []
    monkeypatch.setattr(price_history, "_now", lambda: real_now + timedelta(days=40))
    assert price_history.due_for_refresh() == []  # nobody asked for 30 days: stop fetching


def test_distances_are_between_known_districts_only(monkeypatch):
    places = {"Nagpur": (21.15, 79.09), "Akola": (20.71, 77.0)}
    lookups = []

    async def find(name, state):
        lookups.append(name)
        return {"latitude": places[name][0], "longitude": places[name][1]} if name in places else None

    monkeypatch.setattr(price_history, "find_place", find)
    mandis = [_mandi("Akola APMC", "Akola"), _mandi("Nagpur APMC", "Nagpur"), _mandi("X", "Nowhere")]
    asyncio.run(price_history.add_distances(mandis, "Maharashtra", "Nagpur"))
    akola, nagpur, unknown = (m["distance_km"] for m in mandis)
    assert 215 <= akola <= 230 and nagpur == 0 and unknown is None
    asyncio.run(price_history.add_distances(mandis, "Maharashtra", "Nagpur"))
    assert len(lookups) == 3  # remembered, not asked again
    asyncio.run(price_history.add_distances(mandis, "Maharashtra", None))
    assert all(m["distance_km"] is None for m in mandis)


def test_a_failed_place_lookup_is_tried_again_later(monkeypatch):
    async def down(name, state):
        raise open_meteo.OpenMeteoError("down")

    async def up(name, state):
        return {"latitude": 21.0, "longitude": 79.0}

    monkeypatch.setattr(price_history, "find_place", down)
    assert asyncio.run(price_history._centre("Maharashtra", "Nagpur")) is None
    monkeypatch.setattr(price_history, "find_place", up)
    assert asyncio.run(price_history._centre("Maharashtra", "Nagpur")) == (21.0, 79.0)

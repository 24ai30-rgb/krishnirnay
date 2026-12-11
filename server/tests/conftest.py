import os

# Tests send the fixed development key, whatever key the real server/.env holds.
# An environment variable beats .env in pydantic-settings, and conftest runs
# before any test imports app.config.
os.environ["API_KEY"] = "dev-only-change-me"
# No test may reach the real mandi feed; the ones about it set their own key and a fake client.
os.environ["DATA_GOV_API_KEY"] = ""

import pytest


@pytest.fixture(autouse=True)
def _fresh_rate_limits():
    """Every test comes from the same address; one test's requests must not use up the next one's."""
    from app.core.limits import limiter

    limiter.clear()


@pytest.fixture(autouse=True)
def _own_price_history(tmp_path, monkeypatch):
    """Never the real price file, and never a real place lookup."""
    from app.services import price_history

    async def nowhere(name, state):
        return None

    monkeypatch.setattr(price_history, "DB_PATH", tmp_path / "prices.db")
    monkeypatch.setattr(price_history, "find_place", nowhere)

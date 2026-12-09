import os

# Tests send the fixed development key, whatever key the real server/.env holds.
# An environment variable beats .env in pydantic-settings, and conftest runs
# before any test imports app.config.
os.environ["API_KEY"] = "dev-only-change-me"

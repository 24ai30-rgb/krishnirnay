import asyncio
import io

import pytest
from fastapi import FastAPI, HTTPException
from fastapi.responses import StreamingResponse
from fastapi.testclient import TestClient
from PIL import Image

from app.config import get_settings
from app.core import errors
from app.core.limits import MAX_BODY_BYTES, LimitsMiddleware, RateLimiter, client_ip
from app.main import app as real_app

KEY = {"X-API-Key": "dev-only-change-me"}


def _app() -> FastAPI:
    app = FastAPI()
    errors.install(app)
    app.add_middleware(LimitsMiddleware)

    @app.post("/echo")
    async def echo(body: dict):
        return body

    @app.get("/slow")
    async def slow():
        await asyncio.sleep(5)

    @app.get("/slow-stream")
    async def slow_stream():
        async def parts():
            yield "a"
            await asyncio.sleep(0.3)
            yield "b"
        return StreamingResponse(parts())

    @app.get("/crash")
    async def crash():
        raise RuntimeError("secret path C:/models")

    @app.get("/plain")
    async def plain():
        raise HTTPException(503, "Not now")

    @app.get("/v1/predict/pest")
    async def predict():
        return {}

    @app.get("/health")
    async def health():
        return {}

    return app


@pytest.fixture
def client(monkeypatch):
    monkeypatch.setattr(get_settings(), "request_timeout_seconds", 0.1)
    return TestClient(_app(), raise_server_exceptions=False)


def _error(response) -> str:
    detail = response.json()["detail"]
    assert set(detail) >= {"error", "message"}
    return detail["error"]


def test_one_address_is_slowed_down_and_told_when_to_come_back(client, monkeypatch):
    monkeypatch.setattr(get_settings(), "heavy_requests_per_minute", 3)
    assert [client.get("/v1/predict/pest").status_code for _ in range(4)] == [200, 200, 200, 429]
    refused = client.get("/v1/predict/pest")
    assert _error(refused) == "too_many_requests"
    assert 1 <= int(refused.headers["Retry-After"]) <= 61
    assert client.get("/health").status_code == 200  # checks for "is it awake" are never limited
    assert client.get("/plain").status_code == 503  # light requests have their own count


def test_the_count_starts_again_after_a_minute_and_per_address():
    clock = [0.0]
    limiter = RateLimiter(now=lambda: clock[0])
    assert [limiter.retry_after("a", "heavy", 2) for _ in range(3)] == [0, 0, 61]
    assert limiter.retry_after("b", "heavy", 2) == 0
    clock[0] = 60.0
    assert limiter.retry_after("a", "heavy", 2) == 0
    assert all(limiter.retry_after("a", "light", 0) == 0 for _ in range(500))  # 0 = off


def test_a_caller_cannot_pretend_to_be_another_address():
    scope = {"client": ("10.0.0.1", 1), "headers": [(b"x-forwarded-for", b"6.6.6.6, 49.1.2.3")]}
    assert client_ip(scope, 0) == "10.0.0.1"  # no proxy: the header is just text from the caller
    assert client_ip(scope, 1) == "49.1.2.3"  # one proxy: only what that proxy added
    assert client_ip({"client": ("10.0.0.1", 1), "headers": []}, 1) == "10.0.0.1"


def test_big_bodies_are_refused_with_and_without_a_length(client):
    big = b"x" * (MAX_BODY_BYTES + 1)
    announced = client.post("/echo", content=big)
    assert (announced.status_code, _error(announced)) == (413, "file_too_large")

    def pieces():
        for _ in range(7):
            yield b"x" * (1024 * 1024)
    chunked = client.post("/echo", content=pieces())
    assert (chunked.status_code, _error(chunked)) == (413, "file_too_large")


def test_a_hanging_request_ends_but_a_started_stream_goes_on(client):
    slow = client.get("/slow")
    assert (slow.status_code, _error(slow)) == (504, "timeout")
    assert client.get("/slow-stream").text == "ab"


def test_every_error_has_the_same_shape_and_leaks_nothing(client):
    crash = client.get("/crash")
    assert crash.status_code == 500 and _error(crash) == "server_error"
    assert "secret" not in crash.text
    assert _error(client.get("/plain")) == "unavailable"
    assert _error(client.get("/nowhere")) == "not_found"
    wrong = client.post("/echo", content=b"[1")
    assert wrong.status_code == 422 and _error(wrong) == "invalid_request"


def _photo(fmt="JPEG", size=(64, 64)) -> bytes:
    out = io.BytesIO()
    Image.new("RGB", size, "green").save(out, fmt)
    return out.getvalue()


@pytest.mark.parametrize("path, field", [("/v1/predict/disease", "image"), ("/v1/predict/pest", "file")])
def test_only_real_photos_of_a_sane_size_reach_a_model(path, field):
    client = TestClient(real_app)

    def send(data, kind="image/jpeg"):
        return client.post(path, headers=KEY, files={field: ("a.jpg", data, kind)})

    assert _error(send(_photo("GIF"))) == "unreadable_photo"  # the label says JPEG, the file isn't
    assert _error(send(b"<svg/>", "image/svg+xml")) == "unreadable_photo"
    assert _error(send(_photo(), "text/plain")) == "wrong_file_type"
    assert _error(send(b"")) == "empty_file"
    huge = send(_photo("PNG", (9000, 9000)))  # a few hundred KB on disk, 240 MB unpacked
    assert (huge.status_code, _error(huge)) == (413, "file_too_large")

"""Protects the server from one phone (or one mistake) taking it down.

Per request: how many a minute one address may send, how big the body may be, and how long an answer may
take. Every refusal has the same body as every other error: {"detail": {"error": ..., "message": ...}}.
"""

import asyncio
import time
from collections import defaultdict, deque

from starlette.responses import JSONResponse

from app.config import get_settings

# A 5 MB photo plus the multipart wrapping around it.
MAX_BODY_BYTES = 6 * 1024 * 1024
WINDOW_S = 60.0
# These keep a big model busy. Status checks, the model download and the tiny water model do not.
HEAVY_PREFIXES = ("/v1/predict/disease", "/v1/predict/pest", "/v1/chat", "/v1/local-llm/chat")
MAX_TRACKED = 10_000


def error_body(code: str, message: str) -> dict:
    return {"detail": {"error": code, "message": message}}


def client_ip(scope, trusted_proxy_hops: int) -> str:
    """The caller's address. X-Forwarded-For is only believed for as many proxies as we know stand in front
    of us: anything further left in that header can be typed in by the caller."""
    if trusted_proxy_hops > 0:
        for name, value in scope["headers"]:
            if name == b"x-forwarded-for":
                hops = [part.strip() for part in value.decode("latin-1").split(",") if part.strip()]
                if len(hops) >= trusted_proxy_hops:
                    return hops[-trusted_proxy_hops]
    return scope["client"][0] if scope.get("client") else "unknown"


class RateLimiter:
    """ponytail: counts in this process's memory; move to Redis if the server ever runs as several processes."""

    def __init__(self, now=time.monotonic):
        self._now = now
        self._hits: dict[tuple[str, str], deque] = defaultdict(deque)

    def retry_after(self, ip: str, kind: str, per_minute: int) -> int:
        """0 = go ahead; otherwise the seconds to wait."""
        if per_minute <= 0:
            return 0
        now = self._now()
        if len(self._hits) > MAX_TRACKED:
            for key in [k for k, h in self._hits.items() if not h or now - h[-1] > WINDOW_S]:
                del self._hits[key]
        hits = self._hits[(ip, kind)]
        while hits and now - hits[0] >= WINDOW_S:
            hits.popleft()
        if len(hits) >= per_minute:
            return max(1, int(WINDOW_S - (now - hits[0])) + 1)
        hits.append(now)
        return 0

    def clear(self) -> None:
        self._hits.clear()


limiter = RateLimiter()


class LimitsMiddleware:
    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http":
            return await self.app(scope, receive, send)
        settings = get_settings()
        path = scope["path"]
        started = False
        received = 0
        too_big = False

        async def refuse(status: int, code: str, message: str, headers: dict | None = None):
            nonlocal started
            started = True
            await JSONResponse(error_body(code, message), status_code=status, headers=headers)(scope, receive, send)

        if path != "/health":
            heavy = path.startswith(HEAVY_PREFIXES)
            wait = limiter.retry_after(
                client_ip(scope, settings.trusted_proxy_hops),
                "heavy" if heavy else "light",
                settings.heavy_requests_per_minute if heavy else settings.requests_per_minute,
            )
            if wait:
                return await refuse(429, "too_many_requests", f"Too many requests. Try again in {wait} seconds.",
                                    {"Retry-After": str(wait)})

        too_big_text = "This file is too large (max 5 MB)."
        for name, value in scope["headers"]:
            if name == b"content-length" and value.isdigit() and int(value) > MAX_BODY_BYTES:
                return await refuse(413, "file_too_large", too_big_text)

        async def counted_receive():  # a body sent in chunks announces no length
            nonlocal received, too_big
            message = await receive()
            if message["type"] == "http.request":
                received += len(message.get("body", b""))
                if received > MAX_BODY_BYTES:
                    too_big = True
                    return {"type": "http.disconnect"}
            return message

        try:
            async with asyncio.timeout(settings.request_timeout_seconds) as budget:
                async def watched_send(message):
                    nonlocal started
                    if too_big:
                        return  # whatever the route made of the cut-off body is replaced by the 413 below
                    if message["type"] == "http.response.start":
                        started = True
                        budget.reschedule(None)  # a streamed answer may take longer once it has begun
                    await send(message)

                await self.app(scope, counted_receive, watched_send)
        except TimeoutError:
            if started:
                raise
            return await refuse(504, "timeout", "The server took too long. Please try again.")
        except Exception:
            if not too_big:
                raise
        if too_big and not started:
            await refuse(413, "file_too_large", too_big_text)

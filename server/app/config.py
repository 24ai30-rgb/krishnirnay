from functools import lru_cache

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Server configuration."""

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    # ============================================================
    # API SECURITY
    # ============================================================

    # Must match Android SERVER_API_KEY
    # Not a true secret: it ships inside the APK, where anyone can read it out. It only keeps passers-by
    # away, so no endpoint behind it may change or reveal anything that matters (see docs/api-contract.md).
    api_key: str = "dev-only-change-me"

    # ============================================================
    # LIMITS (app/core/limits.py); 0 requests = no limit
    # ============================================================

    # The pump screen asks 40 times a minute and the ESP32 reports 60 times a minute.
    requests_per_minute: int = 240
    # Photo checks and AI chat.
    heavy_requests_per_minute: int = 20
    request_timeout_seconds: float = 60.0
    # How many proxies WE know stand in front of the server (Render: 1). 0 = ignore X-Forwarded-For.
    trusted_proxy_hops: int = 0

    # ============================================================
    # GEMINI
    # ============================================================

    gemini_api_key: str = ""

    # ============================================================
    # ML MODELS
    # ============================================================

    # Existing disease model placeholder
    disease_model_path: str = "models/disease-v1.onnx"

    # Actual trained Agricultural Risk Model
    risk_model_path: str = "models/risk_model.onnx"

    # ============================================================
    # WEATHER — wires WeatherAPI.com's forecast endpoint
    # (api.weatherapi.com). Requires a real key from
    # https://www.weatherapi.com/my/ ; empty by default means
    # GET /v1/weather honestly reports 503 "unavailable" rather than
    # fabricating a reading. See app/services/weather_provider.py.
    #
    # MARKET — wires data.gov.in's AGMARKNET mandi-price resource.
    # Requires a real key from https://data.gov.in (sent as the
    # `api-key` query parameter, which is what that API actually
    # accepts — not a Bearer header); empty by default means
    # GET /v1/market honestly reports 503 "unavailable" rather than
    # fabricating a price. See app/services/market_provider.py.
    # ============================================================

    weather_api_key: str = ""
    data_gov_api_key: str = ""

    # ============================================================
    # LOCAL LLM (Phase 4E) — a self-hosted Ollama-compatible server,
    # never a cloud LLM. Connection config only (no secret), so a
    # sensible local default is fine; if nothing is listening at
    # local_llm_url, every call honestly reports "unavailable" rather
    # than fabricating a reply. See app/services/local_llm_service.py.
    # ============================================================

    local_llm_provider: str = "ollama"
    # 127.0.0.1 rather than "localhost" on purpose: localhost can resolve to
    # ::1 first and stall on hosts where Ollama only listens on IPv4.
    local_llm_url: str = "http://127.0.0.1:11434"
    # Small on purpose (about 1 GB): the app already explains every decision from its own templates in three
    # languages, so the model only answers free questions and may reword the template. It must do that fast on
    # an ordinary PC or not at all. Want better wording and have the hardware? Set a bigger one in .env.
    local_llm_model: str = "qwen2.5:1.5b"

    # Hindi/Marathi: empty = use local_llm_model. Measured with this app's real fact-list prompts:
    # qwen2.5:3b writes coherent Hindi but unreliable Marathi; Marathi needs qwen2.5:7b (slow without a GPU).
    # The small default is good in English (2 s a reply on an RTX 3050) but wrote nonsense in 1 of 4 Hindi/Marathi
    # tries, which is why a model's wording is always shown under the app's own, never instead of it.
    # A reply in the wrong script or about itself is refused either way, and the app's own text is shown.
    local_llm_model_hi: str = ""
    local_llm_model_mr: str = ""

    # A local port answers at once or isn't listening.
    local_llm_connect_timeout_seconds: float = 2.0
    # Longest silence the farmer waits through before the app's own explanation is shown instead.
    local_llm_read_timeout_seconds: float = 10.0
    # Loading a model from disk takes longer than that, so it happens in the background.
    local_llm_load_timeout_seconds: float = 180.0
    # Caps worst-case latency: a farmer-facing explanation is a few sentences.
    local_llm_num_predict: int = 220
    # How long Ollama keeps the model loaded after a request. Its own default is
    # 5 minutes; reloading a 7B model onto a small GPU took ~80s, so a farmer who
    # asks one question, waits, then asks again would hit that cold start every time.
    local_llm_keep_alive: str = "30m"
    # Low: this layer explains already-computed facts, it doesn't invent any.
    local_llm_temperature: float = 0.2

    # ============================================================
    # IVR (Phase 4G) — no telephony provider is configured by
    # default. A real phone call always requires *some* telephony
    # provider (the network itself is never "offline"); only the AI
    # reasoning behind the call is local/self-hosted. See
    # app/services/ivr_service.py.
    # ============================================================

    ivr_provider: str = ""
    ivr_api_key: str = ""
    ivr_auth_token: str = ""
    ivr_phone_number: str = ""

    # ============================================================
    # CORS
    # ============================================================

    cors_origins: str = ""


@lru_cache
def get_settings() -> Settings:
    """Return cached application settings."""
    return Settings()
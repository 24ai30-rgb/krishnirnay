import asyncio
from contextlib import asynccontextmanager
from datetime import datetime, timezone
import socket
import threading
import time

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel

from app.config import get_settings
from app.core import errors
from app.core.limits import LimitsMiddleware
from app.routers import chat, disease, health, irrigation, ivr, local_llm, market, pest, risk_fusion, weather
from app.services import gemini_proxy, local_llm_service, price_history
from app.services.market_provider import get_market_price


# =========================================================
# SENSOR DATA MODEL
# =========================================================

class SensorData(BaseModel):
    # None = that sensor isn't working/fitted (soil-only firmware with the
    # DHT11 disabled sends null) — never replaced with a made-up number.
    temperature: float | None = None
    humidity: float | None = None
    # Must always be sent; null = the soil sensor is faulty or not calibrated.
    soil_moisture: float | None
    soil_raw: int | None = None


class SensorResponse(BaseModel):
    data: SensorData | None = None


# =========================================================
# LATEST SENSOR DATA
# =========================================================

_latest_sensor: SensorData | None = None
_latest_sensor_at = 0.0  # time.time() when it arrived

# The ESP32 sends every 5 s: an older reading means a dead/unplugged device,
# so it must stop being served as live data.
SENSOR_STALE_S = 30.0


# =========================================================
# UDP AUTO DISCOVERY
# =========================================================

DISCOVERY_PORT = 4210
DISCOVERY_MESSAGE = "KRISHINIRNAY_DISCOVER"
DISCOVERY_RESPONSE_PREFIX = "KRISHINIRNAY_SERVER:"


_discovery_socket = None
_discovery_thread = None
_discovery_stop_event = threading.Event()


# =========================================================
# GET CURRENT WIFI IP
# =========================================================

def _interface_ips() -> list[str]:
    """Return non-loopback IPv4 addresses bound to local interfaces."""
    try:
        infos = socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET)
    except OSError:
        return []
    seen: list[str] = []
    for info in infos:
        ip = info[4][0]
        if not ip.startswith("127.") and ip not in seen:
            seen.append(ip)
    return seen


def get_local_ip(client_ip: str | None = None) -> str | None:
    """Determine the server IP reachable by `client_ip` (or default route if omitted)."""
    if client_ip:
        candidates = _interface_ips()
        client_parts = client_ip.split(".")
        if len(client_parts) == 4:
            for prefix_len in (3, 2):
                for ip in candidates:
                    if ip.split(".")[:prefix_len] == client_parts[:prefix_len]:
                        return ip

    sock = socket.socket(
        socket.AF_INET,
        socket.SOCK_DGRAM,
    )

    try:

        # Used only to determine active network interface.
        sock.connect(
            ("8.8.8.8", 80)
        )

        return sock.getsockname()[0]

    except Exception as error:

        print(
            f"Could not determine local IP: {error}"
        )

        return None

    finally:

        sock.close()


def _send_discovery_reply(
    sock: socket.socket,
    local_ip: str,
    response: str,
    client_address: tuple[str, int],
) -> None:
    """Send UDP discovery response from `local_ip` so multi-homed hosts use the matching NIC."""
    payload = response.encode("utf-8")
    reply_sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        reply_sock.bind((local_ip, 0))
        reply_sock.sendto(payload, client_address)
    except OSError:
        sock.sendto(payload, client_address)
    finally:
        reply_sock.close()


# =========================================================
# UDP DISCOVERY SERVER
# =========================================================

def discovery_worker():

    global _discovery_socket

    try:

        # -------------------------------------------------
        # UDP SOCKET
        # -------------------------------------------------

        sock = socket.socket(
            socket.AF_INET,
            socket.SOCK_DGRAM,
        )

        sock.setsockopt(
            socket.SOL_SOCKET,
            socket.SO_REUSEADDR,
            1,
        )

        sock.settimeout(1.0)

        sock.bind(
            ("0.0.0.0", DISCOVERY_PORT)
        )

        _discovery_socket = sock

        print(
            f"UDP discovery listening on port "
            f"{DISCOVERY_PORT}"
        )

        # -------------------------------------------------
        # LISTEN
        # -------------------------------------------------

        while not _discovery_stop_event.is_set():

            try:

                data, client_address = sock.recvfrom(
                    1024
                )

            except socket.timeout:

                continue

            except OSError:

                break

            message = data.decode(
                "utf-8",
                errors="ignore",
            ).strip()

            print(
                f"UDP discovery request from "
                f"{client_address}: {message}"
            )

            # -------------------------------------------------
            # CHECK DISCOVERY REQUEST
            # -------------------------------------------------

            if message != DISCOVERY_MESSAGE:

                continue

            # -------------------------------------------------
            # FIND CURRENT IP
            # -------------------------------------------------

            local_ip = get_local_ip(client_address[0])

            if not local_ip:

                print(
                    "Discovery request received but "
                    "local IP could not be detected."
                )

                continue

            # -------------------------------------------------
            # SEND SERVER IP
            # -------------------------------------------------

            response = (
                f"{DISCOVERY_RESPONSE_PREFIX}"
                f"{local_ip}:8000"
            )

            try:

                _send_discovery_reply(
                    sock,
                    local_ip,
                    response,
                    client_address,
                )

                print(
                    f"Discovery response sent: "
                    f"{response}"
                )

            except Exception as error:

                print(
                    f"Discovery response failed: {error}"
                )

    except Exception as error:

        print()
        print(
            "=========================================="
        )
        print(
            "UDP DISCOVERY STARTUP FAILED"
        )
        print(
            "=========================================="
        )
        print(
            str(error)
        )
        print(
            "FastAPI will continue normally."
        )
        print(
            "=========================================="
        )
        print()

    finally:

        if _discovery_socket:

            try:
                _discovery_socket.close()
            except Exception:
                pass

            _discovery_socket = None


# =========================================================
# START UDP DISCOVERY
# =========================================================

def start_discovery_server():

    global _discovery_thread

    _discovery_stop_event.clear()

    _discovery_thread = threading.Thread(
        target=discovery_worker,
        daemon=True,
        name="KrishiNirnay-UDP-Discovery",
    )

    _discovery_thread.start()


# =========================================================
# STOP UDP DISCOVERY
# =========================================================

def stop_discovery_server():

    _discovery_stop_event.set()

    global _discovery_socket

    if _discovery_socket:

        try:
            _discovery_socket.close()
        except Exception:
            pass

        _discovery_socket = None


# =========================================================
# FASTAPI LIFESPAN
# =========================================================

@asynccontextmanager
async def lifespan(app: FastAPI):

    # =====================================================
    # LOADED MODELS (for /health only)
    # =====================================================
    # The real Disease model is loaded once, lazily by
    # app.services.disease_ai.disease_model at import time; it used to also
    # be loaded a second time here via a separate DiseaseModel() instance
    # (app.services.disease_model) whose only consumer was this list — i.e.
    # the same ~21MB Keras model held in memory twice for no behavioral
    # reason. Removed: this is just a version label, not a live handle.

    app.state.models_loaded = [
        "disease-v2",
        "soybean-disease-v1",
        "wheat-disease-v1",
        "irrigation-opinion-v2",
    ]


    # =====================================================
    # CURRENT NETWORK IP
    # =====================================================

    local_ip = get_local_ip()


    # =====================================================
    # START UDP DISCOVERY
    # =====================================================

    start_discovery_server()

    # =====================================================
    # PRELOAD THE LOCAL LLM (background — never blocks startup)
    # =====================================================
    # Without this the first question after startup (or after Ollama's idle
    # unload) waits ~80s for the model to load. warm_up() never raises.

    background = [asyncio.create_task(local_llm_service.warm_up())]

    # Daily mandi prices, for "up 6 % this week". Without a data.gov.in key there is nothing to store.
    if get_settings().data_gov_api_key:
        background.append(asyncio.create_task(
            price_history.keep_daily(lambda crop, state: get_market_price(crop, state, asked=False))
        ))


    # =====================================================
    # SERVER INFORMATION
    # =====================================================

    print()
    print(
        "=================================================="
    )
    print(
        "       KRISHINIRNAY FASTAPI SERVER"
    )
    print(
        "=================================================="
    )

    print(
        f"Local IP       : {local_ip}"
    )

    print(
        "HTTP Port      : 8000"
    )

    print(
        f"UDP Discovery  : {DISCOVERY_PORT}"
    )

    print(
        "Discovery Name : KRISHINIRNAY_DISCOVER"
    )

    print()
    print(
        "ESP32 can automatically discover this server."
    )

    print(
        "Sensor API     : POST /api/sensor-data"
    )

    print(
        "Latest Sensor  : GET /api/latest-sensor"
    )

    print(
        "=================================================="
    )
    print()


    try:

        yield

    finally:

        # =================================================
        # STOP UDP DISCOVERY
        # =================================================

        stop_discovery_server()

        for task in background:
            task.cancel()

        # =================================================
        # CLOSE GEMINI
        # =================================================

        await gemini_proxy.close_client()


# =========================================================
# CREATE FASTAPI APP
# =========================================================

def create_app() -> FastAPI:

    settings = get_settings()

    app = FastAPI(
        title="KrishiNirnay Inference Server",
        version="0.1.0",
        lifespan=lifespan,
    )

    errors.install(app)
    app.add_middleware(LimitsMiddleware)


    # =====================================================
    # CORS
    # =====================================================

    origins = [
        origin.strip()
        for origin in settings.cors_origins.split(",")
        if origin.strip()
    ]

    if origins:

        app.add_middleware(
            CORSMiddleware,
            allow_origins=origins,
            allow_credentials=True,
            allow_methods=["*"],
            allow_headers=["*"],
        )


    # =====================================================
    # EXISTING ROUTERS
    # =====================================================

    app.include_router(
        health.router,
        prefix="",
    )

    app.include_router(
        disease.router
    )

    app.include_router(
        chat.router
    )

    app.include_router(
        pest.router
    )

    app.include_router(
        risk_fusion.router
    )

    app.include_router(
        weather.router
    )

    app.include_router(
        market.router
    )

    app.include_router(
        local_llm.router
    )

    app.include_router(
        ivr.router
    )

    # ESP32 pump controller: device-facing (no key, like /api/sensor-data) + app-facing
    app.include_router(
        irrigation.device_router
    )

    app.include_router(
        irrigation.router
    )


    # =====================================================
    # ESP32 → FASTAPI
    # =====================================================

    @app.post(
        "/api/sensor-data"
    )
    async def receive_sensor_data(
        sensor: SensorData,
    ):

        global _latest_sensor, _latest_sensor_at

        _latest_sensor = sensor
        _latest_sensor_at = time.time()

        print()
        print(
            "=========================================="
        )
        print(
            "      ESP32 SENSOR DATA RECEIVED"
        )
        print(
            "=========================================="
        )

        print(
            f"Temperature : {sensor.temperature} °C"
        )

        print(
            f"Humidity    : {sensor.humidity} %"
        )

        print(
            f"Soil Moist. : {sensor.soil_moisture} %"
        )

        print(
            "=========================================="
        )
        print()

        return {
            "status": "ok",
            "message": "Sensor data received",
            "data": sensor.model_dump(),
        }


    # =====================================================
    # ANDROID → LATEST SENSOR
    # =====================================================

    @app.get(
        "/api/latest-sensor"
    )
    async def get_latest_sensor():

        if _latest_sensor is None or time.time() - _latest_sensor_at > SENSOR_STALE_S:
            return {"data": None}

        # 'Z' form: java.time.Instant.parse on Android accepts it everywhere.
        received = datetime.fromtimestamp(_latest_sensor_at, timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%fZ")

        return {"data": {**_latest_sensor.model_dump(), "timestamp": received}}


    return app


# =========================================================
# APPLICATION INSTANCE
# =========================================================

app = create_app()
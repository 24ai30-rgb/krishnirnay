"""One shape for every error: {"detail": {"error": code, "message": text a person can read}}."""

import logging

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException

from app.core.limits import error_body

log = logging.getLogger("krishinirnay")

_CODES = {400: "bad_request", 401: "unauthorized", 404: "not_found", 405: "method_not_allowed",
          413: "file_too_large", 415: "wrong_file_type", 422: "invalid_request", 503: "unavailable"}


async def _http(_: Request, exc: HTTPException) -> JSONResponse:
    if isinstance(exc.detail, dict) and {"error", "message"} <= exc.detail.keys():
        body = {"detail": exc.detail}
    else:
        body = error_body(_CODES.get(exc.status_code, "error"), str(exc.detail))
    return JSONResponse(body, status_code=exc.status_code, headers=exc.headers)


async def _invalid(_: Request, exc: RequestValidationError) -> JSONResponse:
    # Names the fields, never echoes what was sent.
    fields = ", ".join(".".join(str(p) for p in e["loc"][1:]) or str(e["loc"][0]) for e in exc.errors())
    return JSONResponse(error_body("invalid_request", f"Missing or wrong: {fields}."), status_code=422)


async def _crash(request: Request, exc: Exception) -> JSONResponse:
    log.error("Unhandled error on %s", request.url.path, exc_info=exc)
    return JSONResponse(error_body("server_error", "Something went wrong on the server. Please try again."), status_code=500)


def install(app: FastAPI) -> None:
    app.add_exception_handler(HTTPException, _http)
    app.add_exception_handler(RequestValidationError, _invalid)
    app.add_exception_handler(Exception, _crash)

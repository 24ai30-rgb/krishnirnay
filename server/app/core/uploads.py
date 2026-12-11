"""Reads an uploaded photo and refuses anything that isn't a reasonable one."""

import io

from fastapi import HTTPException, UploadFile
from PIL import Image

MAX_UPLOAD_BYTES = 5 * 1024 * 1024
# A 48-megapixel phone photo still passes. Bigger ones are small files that unpack to gigabytes.
MAX_PIXELS = 50_000_000
FORMATS = ("JPEG", "PNG", "WEBP")


def _refuse(status: int, code: str, message: str) -> HTTPException:
    return HTTPException(status_code=status, detail={"error": code, "message": message})


async def read_photo(upload: UploadFile) -> bytes:
    if not (upload.content_type or "").startswith("image/"):
        raise _refuse(415, "wrong_file_type", "Please upload a photo (JPEG, PNG or WebP).")
    data = await upload.read(MAX_UPLOAD_BYTES + 1)
    if len(data) > MAX_UPLOAD_BYTES:
        raise _refuse(413, "file_too_large", "This photo is too large (max 5 MB).")
    if not data:
        raise _refuse(400, "empty_file", "The uploaded photo is empty.")
    try:
        # Reads the header only. The label the sender put on the file is not proof of what is inside.
        with Image.open(io.BytesIO(data), formats=FORMATS) as image:
            width, height = image.size
    except Image.DecompressionBombError as exc:
        raise _refuse(413, "file_too_large", "This photo has too many pixels.") from exc
    except Exception as exc:  # noqa: BLE001 — Pillow raises many kinds for a damaged file
        raise _refuse(400, "unreadable_photo", "Could not read this photo. Please upload a JPEG, PNG or WebP photo.") from exc
    if width * height > MAX_PIXELS:
        raise _refuse(413, "file_too_large", "This photo has too many pixels.")
    return data

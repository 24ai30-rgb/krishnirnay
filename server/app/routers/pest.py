from fastapi import APIRouter, Depends, File, HTTPException, UploadFile
from starlette.concurrency import run_in_threadpool

from app.core.security import verify_api_key
from app.core.uploads import read_photo
from app.services.pest_model import predict_pests
from app.services.photo_gate import PhotoRejected

router = APIRouter(
    prefix="/v1",
    tags=["pest"],
    dependencies=[Depends(verify_api_key)],
)


@router.post("/predict/pest")
async def predict_pest(file: UploadFile = File(...)):
    """Detect agricultural pests from a plant image using YOLOv8."""
    photo = await read_photo(file)
    try:
        result = await run_in_threadpool(predict_pests, photo)
    except PhotoRejected as exc:
        raise HTTPException(status_code=422, detail=exc.detail) from exc
    return {"success": True, "message": "Pest detection completed.", **result}

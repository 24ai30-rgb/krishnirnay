from io import BytesIO

from fastapi import APIRouter, Depends, File, Form, HTTPException, UploadFile
from starlette.concurrency import run_in_threadpool

from app.core.security import verify_api_key
from app.core.uploads import read_photo
from app.services.disease_ai.disease_model import predict_disease
from app.services.photo_gate import PhotoRejected

router = APIRouter(
    prefix="/v1/predict",
    tags=["Disease"],
    dependencies=[Depends(verify_api_key)],
)


@router.post("/disease")
async def disease_prediction(
    image: UploadFile = File(...),
    # The farmer's crop, when the app knows it: only that crop's diseases may be the answer.
    crop: str | None = Form(None, max_length=60),
):
    photo = await read_photo(image)
    try:
        # In a worker thread: the model must not hold up every other request while it thinks.
        return await run_in_threadpool(predict_disease, BytesIO(photo), crop)
    except PhotoRejected as exc:
        raise HTTPException(status_code=422, detail=exc.detail) from exc

from pydantic import BaseModel, ConfigDict, Field


class RiskRequest(BaseModel):
    crop_ID: str
    soil_type: str
    Seedling_Stage: str

    MOI: float = Field(..., description="Soil moisture index")
    temp: float = Field(..., description="Temperature in Celsius")
    humidity: float = Field(..., description="Relative humidity percentage")


class RiskResponse(BaseModel):
    model_config = ConfigDict(protected_namespaces=())

    # 0 = no water needed, 1 = needs water, 2 = borderline. NOT a low/medium/high scale.
    risk_class: int
    meaning: str
    confidence: float | None = None
    probabilities: dict[str, float]
    model_version: str
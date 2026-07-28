"""Common API response schemas."""

from typing import Any

from pydantic import BaseModel, Field


class ErrorDetail(BaseModel):
    """A field-level validation failure."""

    field: str | None = None
    reason: str


class ErrorBody(BaseModel):
    """Machine-readable error information."""

    code: str
    message: str
    details: list[ErrorDetail] = Field(default_factory=list)


class ErrorResponse(BaseModel):
    """Common failure envelope."""

    success: bool = False
    data: None = None
    error: ErrorBody
    request_id: str = Field(alias="requestId")


class SuccessResponse(BaseModel):
    """Common success envelope."""

    success: bool = True
    data: Any
    error: None = None
    request_id: str = Field(alias="requestId")

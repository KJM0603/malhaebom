"""Authentication for service-to-service recorder endpoints."""
import secrets
from fastapi import Depends, Header, HTTPException, status
from app.core.config import Settings, get_settings


def require_recorder_token(
    token: str | None = Header(default=None, alias="X-Recorder-Token"),
    settings: Settings = Depends(get_settings),
) -> None:
    if token is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Missing internal token")
    expected = getattr(settings, "recorder_be_to_ai_token", "") or getattr(settings, "recorder_token", "")
    if not expected or not secrets.compare_digest(token, expected):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Invalid internal token")


def require_callback_token(
    token: str | None = Header(default=None, alias="X-AI-Callback-Token"),
    settings: Settings = Depends(get_settings),
) -> None:
    if token is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Missing callback token")
    expected = getattr(settings, "recorder_ai_to_be_token", "") or getattr(settings, "callback_token", "")
    if not expected or not secrets.compare_digest(token, expected):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Invalid callback token")

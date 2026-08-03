"""Protected recorder worker API."""
from fastapi import APIRouter, Depends, Request, HTTPException
from app.api.dependencies import require_recorder_token
from app.schemas.recorder import (
    ActivateRequest,
    CancelRequest,
    ControlRequest,
    PrepareRequest,
    RecorderResponse,
    TransitionRequest,
)

router = APIRouter(dependencies=[Depends(require_recorder_token)])


def manager(request: Request):
    return request.app.state.recorder_manager


@router.post("/recording-sessions/prepare", response_model=RecorderResponse)
async def prepare(payload: PrepareRequest, request: Request) -> RecorderResponse:
    try:
        return await manager(request).prepare(payload)
    except (ValueError, RuntimeError) as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc


@router.post("/recording-sessions/{session_id}/activate", response_model=RecorderResponse)
async def activate(session_id: str, payload: ActivateRequest, request: Request) -> RecorderResponse:
    if payload.session_id is not None and payload.session_id != session_id:
        raise HTTPException(status_code=409, detail="session_id mismatch")
    try:
        return await manager(request).activate(payload.model_copy(update={"session_id": session_id}))
    except ValueError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc


@router.post("/recording-sessions/{session_id}/transition", response_model=RecorderResponse)
@router.post("/recording-sessions/{session_id}/transitions", response_model=RecorderResponse, include_in_schema=False)
async def transition(session_id: str, payload: TransitionRequest, request: Request) -> RecorderResponse:
    if payload.session_id is not None and payload.session_id != session_id:
        raise HTTPException(status_code=409, detail="session_id mismatch")
    try:
        return await manager(request).transition(payload.model_copy(update={"session_id": session_id}))
    except ValueError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc


@router.post("/recording-sessions/{session_id}/pause", response_model=RecorderResponse)
async def pause(session_id: str, payload: ControlRequest, request: Request) -> RecorderResponse:
    if payload.session_id is not None and payload.session_id != session_id:
        raise HTTPException(status_code=409, detail="session_id mismatch")
    try:
        return await manager(request).pause(payload.model_copy(update={"session_id": session_id}))
    except ValueError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc


@router.post("/recording-sessions/{session_id}/resume", response_model=RecorderResponse)
async def resume(session_id: str, payload: ControlRequest, request: Request) -> RecorderResponse:
    if payload.session_id is not None and payload.session_id != session_id:
        raise HTTPException(status_code=409, detail="session_id mismatch")
    try:
        return await manager(request).resume(payload.model_copy(update={"session_id": session_id}))
    except ValueError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc


@router.post("/recording-sessions/{session_id}/cancel", response_model=RecorderResponse)
async def cancel(
    session_id: str, payload: CancelRequest, request: Request
) -> RecorderResponse:
    try:
        return await manager(request).cancel(session_id, payload)
    except ValueError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc

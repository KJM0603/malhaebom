"""토론 컨텍스트 사전 생성 및 진행 상태 API."""

from fastapi import APIRouter, Request, status

from app.schemas.common import SuccessResponse
from app.schemas.debate_context import (
    DebateContextCreateRequest,
    DebateStatusUpdateRequest,
)
from app.stores.debate_context import debate_context_store


router = APIRouter(tags=["debate-contexts"])


def success(request: Request, data: object) -> SuccessResponse:
    return SuccessResponse(data=data, requestId=request.state.request_id)


@router.post(
    "/debate-contexts",
    status_code=status.HTTP_201_CREATED,
    response_model=SuccessResponse,
)
async def create_debate_context(
    payload: DebateContextCreateRequest,
    request: Request,
) -> SuccessResponse:
    """이미 실행 중인 토론의 전체 발언 슬롯을 미리 등록한다."""

    context = debate_context_store.create(payload)
    return success(request, context)


@router.get(
    "/debate-contexts/{debate_id}",
    response_model=SuccessResponse,
)
async def get_debate_context(debate_id: str, request: Request) -> SuccessResponse:
    context = debate_context_store.require(debate_id)
    return success(request, context)


@router.patch(
    "/debate-contexts/{debate_id}/status",
    response_model=SuccessResponse,
)
async def update_debate_status(
    debate_id: str,
    payload: DebateStatusUpdateRequest,
    request: Request,
) -> SuccessResponse:
    context = debate_context_store.transition_status(debate_id, payload.status)
    return success(request, context)

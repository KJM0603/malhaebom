"""SSAFY GMS OpenAI 호환 Chat Completions 평가 client."""

from __future__ import annotations

import logging
from time import perf_counter
from typing import Any

import httpx
from prometheus_client import Histogram
from pydantic import BaseModel

from app.clients.structured_output import build_strict_response_format
from app.core.config import Settings
from app.errors import (
    EvaluationInvalidResponseError,
    EvaluationProviderError,
    EvaluationRefusalError,
    EvaluationTimeoutError,
)
from app.schemas.evaluation_generation import (
    IndividualEvaluationGenerationResult,
    TeamEvaluationGenerationResult,
)
from app.schemas.growth import GrowthNarrativeResult
from app.schemas.judge_evaluation import (
    IndividualJudgeResult,
    TeamJudgeResult,
)


logger = logging.getLogger(__name__)

_RETRYABLE_HTTP_STATUS_CODES = {408, 409, 425, 429}

GMS_EVALUATION_SECONDS = Histogram(
    "gms_evaluation_seconds",
    "GMS 평가 LLM 요청이 끝날 때까지 걸린 시간",
    labelnames=("schema", "outcome"),
    buckets=(1.0, 2.0, 5.0, 10.0, 20.0, 30.0, 60.0, 120.0),
)


class GmsEvaluationLlmClient:
    """팀·개인 평가 프롬프트를 strict JSON 문자열로 생성한다."""

    def __init__(
        self,
        settings: Settings,
        transport: httpx.AsyncBaseTransport | None = None,
    ) -> None:
        self._settings = settings
        self._transport = transport

    async def generate_team_evaluation(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        """양 팀 전략 요약과 T1~T4 평가 JSON을 생성한다."""

        return await self._generate(
            system_prompt=system_prompt,
            user_prompt=user_prompt,
            result_schema=TeamEvaluationGenerationResult,
            schema_name="team_evaluation",
        )

    async def generate_individual_evaluation(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        """한 사용자의 P1~P4 평가 JSON을 생성한다."""

        return await self._generate(
            system_prompt=system_prompt,
            user_prompt=user_prompt,
            result_schema=IndividualEvaluationGenerationResult,
            schema_name="individual_evaluation",
        )

    async def generate_growth_feedback(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        """결정적 누적 판정에 대한 학생용 표현 JSON을 생성한다."""

        return await self._generate(
            system_prompt=system_prompt,
            user_prompt=user_prompt,
            result_schema=GrowthNarrativeResult,
            schema_name="individual_growth_feedback",
        )

    async def generate_individual_judge(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        """후보 개인 평가에 대한 P1~P4 Judge 판정 JSON을 생성한다."""

        return await self._generate(
            system_prompt=system_prompt,
            user_prompt=user_prompt,
            result_schema=IndividualJudgeResult,
            schema_name="individual_judge",
        )

    async def generate_team_judge(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        """후보 팀 평가에 대한 T1~T4 Judge 판정 JSON을 생성한다."""

        return await self._generate(
            system_prompt=system_prompt,
            user_prompt=user_prompt,
            result_schema=TeamJudgeResult,
            schema_name="team_judge",
        )

    async def _generate(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
        result_schema: type[BaseModel],
        schema_name: str,
    ) -> str:
        started = perf_counter()
        outcome = "error"
        try:
            content = await self._generate_once(
                system_prompt=system_prompt,
                user_prompt=user_prompt,
                result_schema=result_schema,
                schema_name=schema_name,
            )
            outcome = "success"
            return content
        except EvaluationTimeoutError:
            outcome = "timeout"
            raise
        finally:
            GMS_EVALUATION_SECONDS.labels(
                schema=schema_name, outcome=outcome
            ).observe(perf_counter() - started)

    async def _generate_once(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
        result_schema: type[BaseModel],
        schema_name: str,
    ) -> str:
        if not self._settings.gms_key:
            raise EvaluationProviderError(retryable=False)

        request_body = {
            "model": self._settings.gms_evaluation_model,
            "messages": [
                {"role": "developer", "content": system_prompt},
                {"role": "user", "content": user_prompt},
            ],
            "response_format": build_strict_response_format(
                result_schema,
                name=schema_name,
            ),
            "max_completion_tokens": (
                self._settings.gms_evaluation_max_completion_tokens
            ),
            "store": False,
        }
        if self._settings.gms_evaluation_reasoning_effort:
            request_body["reasoning_effort"] = (
                self._settings.gms_evaluation_reasoning_effort
            )
        headers = {
            "Authorization": f"Bearer {self._settings.gms_key}",
            "Content-Type": "application/json",
        }

        started_at = perf_counter()
        logger.info(
            "GMS evaluation request started model=%s schema=%s",
            self._settings.gms_evaluation_model,
            schema_name,
        )
        try:
            async with httpx.AsyncClient(
                timeout=self._settings.evaluation_attempt_timeout_seconds,
                transport=self._transport,
            ) as client:
                response = await client.post(
                    self._settings.gms_evaluation_url,
                    headers=headers,
                    json=request_body,
                )
        except httpx.TimeoutException as exc:
            logger.warning(
                "GMS evaluation timed out model=%s schema=%s "
                "timeout_seconds=%s",
                self._settings.gms_evaluation_model,
                schema_name,
                self._settings.evaluation_attempt_timeout_seconds,
            )
            raise EvaluationTimeoutError() from exc
        except httpx.RequestError as exc:
            logger.warning(
                "GMS evaluation transport error model=%s schema=%s "
                "error_type=%s",
                self._settings.gms_evaluation_model,
                schema_name,
                type(exc).__name__,
            )
            raise EvaluationProviderError(retryable=True) from exc

        elapsed_ms = round((perf_counter() - started_at) * 1000)
        if response.status_code >= 400:
            retryable = (
                response.status_code in _RETRYABLE_HTTP_STATUS_CODES
                or response.status_code >= 500
            )
            logger.warning(
                "GMS evaluation provider error status_code=%d model=%s "
                "schema=%s retryable=%s elapsed_ms=%d",
                response.status_code,
                self._settings.gms_evaluation_model,
                schema_name,
                retryable,
                elapsed_ms,
            )
            raise EvaluationProviderError(
                retryable=retryable,
                status_code=response.status_code,
            )

        content, finish_reason = _extract_completion(response)
        logger.info(
            "GMS evaluation succeeded status_code=%d model=%s schema=%s "
            "finish_reason=%s elapsed_ms=%d",
            response.status_code,
            self._settings.gms_evaluation_model,
            schema_name,
            finish_reason,
            elapsed_ms,
        )
        return content


def _extract_completion(response: httpx.Response) -> tuple[str, str]:
    """provider envelope에서 검증 대상 content만 안전하게 추출한다."""

    try:
        payload: Any = response.json()
    except ValueError as exc:
        raise EvaluationInvalidResponseError() from exc

    if not isinstance(payload, dict):
        raise EvaluationInvalidResponseError()
    choices = payload.get("choices")
    if not isinstance(choices, list) or not choices:
        raise EvaluationInvalidResponseError()

    first_choice = choices[0]
    if not isinstance(first_choice, dict):
        raise EvaluationInvalidResponseError()
    message = first_choice.get("message")
    if not isinstance(message, dict):
        raise EvaluationInvalidResponseError()

    refusal = message.get("refusal")
    if isinstance(refusal, str) and refusal.strip():
        raise EvaluationRefusalError()

    finish_reason = first_choice.get("finish_reason")
    if finish_reason != "stop":
        raise EvaluationInvalidResponseError(
            "평가 모델 응답이 정상적으로 완료되지 않았습니다."
        )

    content = message.get("content")
    if not isinstance(content, str) or not content.strip():
        raise EvaluationInvalidResponseError()
    return content, finish_reason

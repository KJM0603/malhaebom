"""GMS 평가 Structured Outputs 스키마 계약 테스트."""

from __future__ import annotations

from typing import Any

import pytest
from pydantic import BaseModel

from app.clients.structured_output import build_strict_response_format
from app.schemas.evaluation import (
    IndividualEvaluationResult,
    TeamEvaluationBatchResult,
)


@pytest.mark.parametrize(
    ("result_schema", "name"),
    [
        (TeamEvaluationBatchResult, "team_evaluation"),
        (IndividualEvaluationResult, "individual_evaluation"),
    ],
)
def test_strict_schema_requires_every_object_property(
    result_schema: type[BaseModel],
    name: str,
) -> None:
    """모든 객체는 정의된 필드만 허용하며 전 필드를 required로 만든다."""

    response_format = build_strict_response_format(result_schema, name=name)
    schema = response_format["json_schema"]["schema"]

    for object_schema in _find_object_schemas(schema):
        properties = object_schema["properties"]
        assert object_schema["additionalProperties"] is False
        assert object_schema["required"] == list(properties)


def test_strict_schema_keeps_nullable_field_required_without_default() -> None:
    """선택 값은 null union으로 유지하되 strict 규칙상 필드 자체는 요구한다."""

    response_format = build_strict_response_format(
        IndividualEvaluationResult,
        name="individual_evaluation",
    )
    schema = response_format["json_schema"]["schema"]
    transcript_feedback = schema["$defs"]["TranscriptFeedback"]
    suggested_phrase = transcript_feedback["properties"]["suggested_phrase"]

    assert "suggested_phrase" in transcript_feedback["required"]
    assert {"type": "null"} in suggested_phrase["anyOf"]
    assert "default" not in suggested_phrase


def test_response_format_uses_chat_completions_json_schema_shape() -> None:
    """GMS Chat Completions에 전달할 response_format 외피를 고정한다."""

    response_format = build_strict_response_format(
        TeamEvaluationBatchResult,
        name="team_evaluation",
    )

    assert response_format["type"] == "json_schema"
    assert response_format["json_schema"]["name"] == "team_evaluation"
    assert response_format["json_schema"]["strict"] is True
    assert response_format["json_schema"]["schema"]["type"] == "object"


def test_build_does_not_mutate_pydantic_schema() -> None:
    """provider용 정규화가 애플리케이션 원본 스키마를 바꾸지 않는다."""

    before = IndividualEvaluationResult.model_json_schema()

    build_strict_response_format(
        IndividualEvaluationResult,
        name="individual_evaluation",
    )

    assert IndividualEvaluationResult.model_json_schema() == before


@pytest.mark.parametrize("name", ["", "contains space", "x" * 65])
def test_schema_name_rejects_unsupported_values(name: str) -> None:
    """provider가 허용하지 않는 스키마 이름은 호출 전에 거부한다."""

    with pytest.raises(ValueError):
        build_strict_response_format(
            IndividualEvaluationResult,
            name=name,
        )


def _find_object_schemas(node: Any) -> list[dict[str, Any]]:
    found: list[dict[str, Any]] = []
    if isinstance(node, list):
        for item in node:
            found.extend(_find_object_schemas(item))
    elif isinstance(node, dict):
        if node.get("type") == "object" and isinstance(
            node.get("properties"),
            dict,
        ):
            found.append(node)
        for value in node.values():
            found.extend(_find_object_schemas(value))
    return found

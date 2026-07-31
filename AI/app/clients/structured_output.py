"""OpenAI 호환 Structured Outputs용 JSON Schema 변환."""

from __future__ import annotations

import re
from copy import deepcopy
from typing import Any

from pydantic import BaseModel

_SCHEMA_NAME_PATTERN = re.compile(r"^[A-Za-z0-9_-]{1,64}$")
_UNSUPPORTED_COMPOSITION_KEYWORDS = {
    "allOf",
    "not",
    "dependentRequired",
    "dependentSchemas",
    "if",
    "then",
    "else",
}


def build_strict_response_format(
    result_schema: type[BaseModel],
    *,
    name: str,
) -> dict[str, Any]:
    """Pydantic 모델을 Chat Completions strict response_format으로 변환한다.

    Structured Outputs는 모든 객체 필드가 required이고 각 객체에
    additionalProperties=false가 있어야 한다. 기본값은 생성 규칙으로
    사용하지 않고, 최종 응답은 기존 Pydantic 모델이 다시 검증한다.
    """

    if not _SCHEMA_NAME_PATTERN.fullmatch(name):
        raise ValueError(
            "Structured Output schema name must contain 1-64 letters, "
            "numbers, underscores, or hyphens"
        )

    schema = deepcopy(result_schema.model_json_schema())
    _normalize_strict_schema(schema)

    if schema.get("type") != "object":
        raise ValueError("Structured Output root schema must be an object")

    return {
        "type": "json_schema",
        "json_schema": {
            "name": name,
            "strict": True,
            "schema": schema,
        },
    }


def _normalize_strict_schema(node: Any) -> None:
    """strict JSON Schema subset에 맞게 사본을 재귀 정규화한다."""

    if isinstance(node, list):
        for item in node:
            _normalize_strict_schema(item)
        return

    if not isinstance(node, dict):
        return

    node.pop("default", None)
    for keyword in _UNSUPPORTED_COMPOSITION_KEYWORDS:
        node.pop(keyword, None)

    properties = node.get("properties")
    if node.get("type") == "object" and isinstance(properties, dict):
        node["required"] = list(properties)
        node["additionalProperties"] = False

    for value in node.values():
        _normalize_strict_schema(value)

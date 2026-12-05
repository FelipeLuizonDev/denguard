"""Leitura da resposta final do modelo: extrai o JSON, valida o formato e confere a evidência (ADR 0007)."""

from __future__ import annotations

import json
import re
from collections.abc import Mapping
from decimal import Decimal, InvalidOperation

from pydantic import ValidationError

from denguard_agent.domain.result import AnalysisResult

_THINK = re.compile(r"<think>.*?</think>", re.DOTALL | re.IGNORECASE)
_FENCE = re.compile(r"```[a-zA-Z]*")

_MESSAGES = {
    "extra_forbidden": "campo não previsto no formato",
    "missing": "é obrigatório",
    "enum": "deve ser LOW, MODERATE, HIGH ou INSUFFICIENT",
    "too_short": "tem itens de menos",
    "too_long": "tem itens demais",
    "decimal_parsing": "deve ser um número",
    "decimal_type": "deve ser um número",
    "string_type": "deve ser um texto",
    "list_type": "deve ser uma lista",
}


class OutputError(ValueError):
    """Resposta final inválida; `errors` vai ao modelo como correção."""

    def __init__(self, errors: list[str]) -> None:
        super().__init__("; ".join(errors))
        self.errors = errors


def extract_json(text: str) -> str:
    """Remove o bloco `<think>` e as cercas de código e devolve o trecho do primeiro `{` ao último `}`."""
    cleaned = _FENCE.sub("", _THINK.sub("", text or "")).strip()
    start, end = cleaned.find("{"), cleaned.rfind("}")
    return cleaned[start:end + 1] if 0 <= start < end else cleaned


def parse_result(text: str, seen: Mapping[str, Decimal]) -> AnalysisResult:
    """Valida a resposta e confere cada evidência com os indicadores que as ferramentas devolveram neste job.

    Todos os problemas voltam juntos em `OutputError`.
    """
    try:
        data = json.loads(extract_json(text))
    except json.JSONDecodeError:
        raise OutputError(["a resposta final não é um JSON válido; responda só com o objeto JSON"]) from None
    if not isinstance(data, dict):
        raise OutputError(["a resposta final deve ser um objeto JSON"])

    errors = _evidence_errors(data.get("evidence"), seen)
    try:
        result = AnalysisResult.model_validate(data)
    except ValidationError as error:
        errors = [_describe(item) for item in error.errors()] + errors
        raise OutputError(errors) from None
    if errors:
        raise OutputError(errors)
    return result


def _evidence_errors(evidence: object, seen: Mapping[str, Decimal]) -> list[str]:
    if not isinstance(evidence, list):
        return []
    errors = []
    for index, item in enumerate(evidence):
        if not isinstance(item, dict) or not isinstance(item.get("sourceId"), str):
            continue
        source = item["sourceId"].strip()
        if source not in seen:
            errors.append(f"evidence.{index}.sourceId: '{source}' não foi devolvido por nenhuma ferramenta "
                          "nesta análise")
            continue
        try:
            value = Decimal(str(item.get("value")))
        except InvalidOperation:
            continue
        if value != seen[source]:
            errors.append(f"evidence.{index}.value: o valor de '{source}' nas ferramentas é {seen[source]}")
    return errors


def _describe(error: dict) -> str:
    location = ".".join(str(part) for part in error["loc"]) or "resposta"
    message = _MESSAGES.get(error["type"]) or str(error["msg"]).removeprefix("Value error, ")
    return f"{location}: {message}"

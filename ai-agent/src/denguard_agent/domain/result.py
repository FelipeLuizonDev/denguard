"""Resultado da análise como o modelo deve escrevê-lo, com as mesmas regras do backend (T1.10)."""

from __future__ import annotations

from decimal import Decimal
from enum import StrEnum

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

MAX_JUSTIFICATION = 2000
MAX_EVIDENCE = 10
MAX_INDICATOR = 100
MAX_LIMITATIONS = 5
MAX_RECOMMENDATIONS = 5
MAX_ITEM = 300


class AttentionLevel(StrEnum):
    """Nível de atenção estimado; sem dados suficientes, `INSUFFICIENT`."""

    LOW = "LOW"
    MODERATE = "MODERATE"
    HIGH = "HIGH"
    INSUFFICIENT = "INSUFFICIENT"


def clean_text(value: str, maximum: int, multiline: bool = False) -> str:
    """Tira os espaços das pontas e recusa texto vazio, longo demais ou com caractere de controle."""
    text = value.strip()
    if not text:
        raise ValueError("não pode ser vazio")
    if len(text) > maximum:
        raise ValueError(f"deve ter no máximo {maximum} caracteres")
    allowed = {"\n", "\r", "\t"} if multiline else set()
    if any(ord(char) < 32 and char not in allowed or ord(char) == 127 for char in text):
        raise ValueError("contém caracteres de controle")
    return text


class Evidence(BaseModel):
    """Evidência citada pelo modelo; `sourceId` é o `id` de um indicador devolvido por uma ferramenta."""

    model_config = ConfigDict(extra="forbid", populate_by_name=True)

    indicator: str
    value: Decimal
    source_id: str = Field(alias="sourceId")

    @field_validator("indicator")
    @classmethod
    def _indicator(cls, value: str) -> str:
        return clean_text(value, MAX_INDICATOR)

    @field_validator("source_id")
    @classmethod
    def _source(cls, value: str) -> str:
        return clean_text(value, MAX_INDICATOR)


class AnalysisResult(BaseModel):
    """Resposta final do modelo. Campos fora do formato (por exemplo, `confidence`) são recusados."""

    model_config = ConfigDict(extra="forbid")

    level: AttentionLevel
    justification: str
    evidence: list[Evidence] = Field(max_length=MAX_EVIDENCE)
    limitations: list[str] = Field(min_length=1, max_length=MAX_LIMITATIONS)
    recommendations: list[str] = Field(default_factory=list, max_length=MAX_RECOMMENDATIONS)

    @field_validator("justification")
    @classmethod
    def _justification(cls, value: str) -> str:
        return clean_text(value, MAX_JUSTIFICATION, multiline=True)

    @field_validator("limitations", "recommendations")
    @classmethod
    def _items(cls, values: list[str]) -> list[str]:
        return [clean_text(item, MAX_ITEM) for item in values]

    @model_validator(mode="after")
    def _evidence_required(self) -> AnalysisResult:
        if self.level is not AttentionLevel.INSUFFICIENT and not self.evidence:
            raise ValueError("evidence: precisa de ao menos 1 item quando o nível não é INSUFFICIENT")
        return self

    def to_request(self, model: str, prompt_version: str) -> dict:
        """Corpo de `POST /api/internal/analyses/{id}/result`; modelo e versão do prompt vêm do worker."""
        return {
            "level": self.level.value,
            "justification": self.justification,
            "evidence": [
                {"indicator": item.indicator, "value": _number(item.value), "sourceId": item.source_id}
                for item in self.evidence
            ],
            "limitations": list(self.limitations),
            "recommendations": list(self.recommendations),
            "model": model,
            "promptVersion": prompt_version,
        }


def _number(value: Decimal) -> int | float:
    """Número JSON: inteiro quando não há casas decimais."""
    return int(value) if value == value.to_integral_value() and value.as_tuple().exponent >= 0 else float(value)

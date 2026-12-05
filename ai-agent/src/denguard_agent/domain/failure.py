"""Falhas que o worker relata ao backend, com mensagem fixa e sem detalhe técnico (ADR 0007)."""

from __future__ import annotations

from dataclasses import dataclass
from enum import StrEnum


class FailureCode(StrEnum):
    """Códigos aceitos em `POST /api/internal/analyses/{id}/failure` (T1.10)."""

    WORKER_ERROR = "WORKER_ERROR"
    INVALID_OUTPUT = "INVALID_OUTPUT"
    TIMEOUT = "TIMEOUT"
    MODEL_UNAVAILABLE = "MODEL_UNAVAILABLE"


@dataclass(frozen=True)
class Failure:
    code: FailureCode
    message: str
    retryable: bool

    def to_request(self) -> dict:
        return {"code": self.code.value, "message": self.message, "retryable": self.retryable}


_FAILURES = {
    FailureCode.MODEL_UNAVAILABLE: Failure(FailureCode.MODEL_UNAVAILABLE, "O modelo de IA não está disponível.", True),
    FailureCode.TIMEOUT: Failure(FailureCode.TIMEOUT, "A análise não terminou dentro do prazo.", True),
    FailureCode.INVALID_OUTPUT: Failure(
        FailureCode.INVALID_OUTPUT, "O modelo não produziu um resultado válido.", True),
    FailureCode.WORKER_ERROR: Failure(FailureCode.WORKER_ERROR, "Erro interno do worker de IA.", False),
}


def failure_for(code: FailureCode) -> Failure:
    return _FAILURES[code]

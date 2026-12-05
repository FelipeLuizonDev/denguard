"""Cliente da API interna do Denguard (`/api/internal/**`, ADR 0006). Só HTTP: sem regra de negócio."""

from __future__ import annotations

import httpx

from denguard_agent.domain.contract import ClaimedJob, ToolResult
from denguard_agent.domain.failure import Failure

WORKER_KEY_HEADER = "X-Worker-Key"
LEASE_HEADER = "X-Lease-Token"
BASE = "/api/internal/analyses"


class ApiError(Exception):
    """Resposta inesperada da API."""


class ApiUnauthorized(ApiError):
    """A API recusou a chave do worker (401): não adianta tentar de novo."""


class ApiUnavailable(ApiError):
    """API fora do ar, lenta ou com erro 5xx: tentar de novo mais tarde."""


class LeaseLost(ApiError):
    """O job não está mais com este worker (409) ou não existe (404): abandonar sem relatar falha."""


class ResultRejected(ApiError):
    """O backend recusou o resultado (400); `fields` vai ao modelo como correção."""

    def __init__(self, fields: dict[str, str]) -> None:
        super().__init__("resultado recusado pelo backend")
        self.fields = fields


class DenguardApiClient:
    def __init__(self, http: httpx.Client, worker_key: str) -> None:
        self._http = http
        self._key = worker_key

    def claim(self) -> ClaimedJob | None:
        """Próximo job da fila, ou `None` se não houver (204)."""
        response = self._send("POST", f"{BASE}/claim")
        if response.status_code == httpx.codes.NO_CONTENT:
            return None
        return ClaimedJob.model_validate(response.json())

    def call_tool(self, job: ClaimedJob, route: str) -> ToolResult:
        response = self._send("GET", f"{BASE}/{job.id}/tools/{route}", job)
        return ToolResult.model_validate(response.json())

    def submit_result(self, job: ClaimedJob, body: dict) -> None:
        self._send("POST", f"{BASE}/{job.id}/result", job, body)

    def report_failure(self, job: ClaimedJob, failure: Failure) -> None:
        self._send("POST", f"{BASE}/{job.id}/failure", job, failure.to_request())

    def _send(self, method: str, path: str, job: ClaimedJob | None = None, body: dict | None = None) -> httpx.Response:
        headers = {WORKER_KEY_HEADER: self._key}
        if job is not None:
            headers[LEASE_HEADER] = str(job.lease_token)
        try:
            response = self._http.request(method, path, headers=headers, json=body)
        except httpx.HTTPError as error:
            raise ApiUnavailable(type(error).__name__) from None
        status = response.status_code
        if status < 300:
            return response
        if status == httpx.codes.UNAUTHORIZED:
            raise ApiUnauthorized("chave do worker recusada")
        if status in (httpx.codes.NOT_FOUND, httpx.codes.CONFLICT) and job is not None:
            raise LeaseLost(str(status))
        if status == httpx.codes.BAD_REQUEST and body is not None:
            raise ResultRejected(_fields(response))
        if status >= 500:
            raise ApiUnavailable(str(status))
        raise ApiError(str(status))


def _fields(response: httpx.Response) -> dict[str, str]:
    try:
        fields = response.json().get("fields") or {}
    except ValueError:
        return {}
    return {str(key): str(value) for key, value in fields.items()}

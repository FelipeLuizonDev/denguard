"""Clientes HTTP da API Denguard e do Ollama, e o contrato com `api/openapi.yaml` (SCN-RF09-27)."""

import json
from datetime import UTC, datetime
from decimal import Decimal
from pathlib import Path

import httpx
import pytest
import yaml

from denguard_agent.clients.denguard_api import (
    ApiUnauthorized,
    ApiUnavailable,
    DenguardApiClient,
    LeaseLost,
    ResultRejected,
)
from denguard_agent.clients.ollama import ModelTimeout, ModelUnavailable, OllamaClient
from denguard_agent.domain.contract import ClaimedJob, ToolResult
from denguard_agent.domain.failure import FailureCode, failure_for

KEY = "chave-ficticia-do-worker-com-mais-de-32-caracteres"
JOB_ID = "4c2a6f3e-0000-4000-8000-000000000001"
LEASE = "9b1d2c3e-0000-4000-8000-000000000002"
REGION = {"id": "00000000-0000-0000-0000-000000000001", "name": "Americana Sudoeste"}
OPENAPI = Path(__file__).resolve().parents[2] / "api" / "openapi.yaml"

CLAIM = {
    "id": JOB_ID,
    "leaseToken": LEASE,
    "leaseExpiresAt": "2026-12-05T12:05:00Z",
    "attempt": 1,
    "region": REGION,
    "windowDays": 30,
    "windowStart": "2026-11-05T12:00:00Z",
    "windowEnd": "2026-12-05T12:00:00Z",
}
TOOL = {
    "region": REGION,
    "window": {"days": 30, "start": "2026-11-05T12:00:00Z", "end": "2026-12-05T12:00:00Z",
               "previousStart": "2026-10-06T12:00:00Z"},
    "indicators": [{"id": "current.total", "value": 12}, {"id": "current.pendingShare", "value": 0.75}],
}


def api_with(handler) -> tuple[DenguardApiClient, list[httpx.Request]]:
    requests: list[httpx.Request] = []

    def record(request: httpx.Request) -> httpx.Response:
        requests.append(request)
        return handler(request)

    http = httpx.Client(transport=httpx.MockTransport(record), base_url="http://localhost:8080")
    return DenguardApiClient(http, KEY), requests


def job() -> ClaimedJob:
    return ClaimedJob.model_validate(CLAIM)


def test_claimReturnsTheJobAndSendsTheWorkerKey():
    api, requests = api_with(lambda request: httpx.Response(200, json=CLAIM))

    claimed = api.claim()

    assert claimed.id == JOB_ID
    assert str(claimed.lease_token) == LEASE
    assert claimed.lease_expires_at == datetime(2026, 12, 5, 12, 5, tzinfo=UTC)
    assert claimed.attempt == 1
    assert claimed.region.name == "Americana Sudoeste"
    assert requests[0].method == "POST"
    assert requests[0].url.path == "/api/internal/analyses/claim"
    assert requests[0].headers["X-Worker-Key"] == KEY


def test_emptyQueueReturnsNone():
    api, _ = api_with(lambda request: httpx.Response(204))

    assert api.claim() is None


@pytest.mark.parametrize(
    ("response", "error"),
    [
        (httpx.Response(401, json={"code": "UNAUTHENTICATED"}), ApiUnauthorized),
        (httpx.Response(500, json={"code": "INTERNAL_ERROR"}), ApiUnavailable),
        (httpx.Response(503), ApiUnavailable),
    ],
)
def test_claimErrors(response, error):
    api, _ = api_with(lambda request: response)

    with pytest.raises(error):
        api.claim()


def test_unreachableApiIsUnavailable():
    def refuse(request):
        raise httpx.ConnectError("recusada", request=request)

    api, _ = api_with(refuse)

    with pytest.raises(ApiUnavailable):
        api.claim()


def test_toolCallUsesFixedRouteAndLease():
    api, requests = api_with(lambda request: httpx.Response(200, json=TOOL))

    result = api.call_tool(job(), "compare-periods")

    assert result.indicator_map() == {"current.total": Decimal("12"), "current.pendingShare": Decimal("0.75")}
    assert requests[0].method == "GET"
    assert requests[0].url.path == f"/api/internal/analyses/{JOB_ID}/tools/compare-periods"
    assert requests[0].headers["X-Lease-Token"] == LEASE
    assert requests[0].headers["X-Worker-Key"] == KEY


@pytest.mark.parametrize("status", [404, 409])
def test_lostLeaseOrMissingJob(status):
    api, _ = api_with(lambda request: httpx.Response(status, json={"code": "ANALYSIS_LEASE_CONFLICT"}))

    with pytest.raises(LeaseLost):
        api.call_tool(job(), "indicators")
    with pytest.raises(LeaseLost):
        api.submit_result(job(), {"level": "LOW"})
    with pytest.raises(LeaseLost):
        api.report_failure(job(), failure_for(FailureCode.TIMEOUT))


def test_resultIsPostedAndRejectionCarriesFields():
    body = {"level": "LOW", "model": "qwen3:4b"}
    api, requests = api_with(lambda request: httpx.Response(200, json={"status": "COMPLETED"}))

    api.submit_result(job(), body)

    assert requests[0].url.path == f"/api/internal/analyses/{JOB_ID}/result"
    assert requests[0].headers["X-Lease-Token"] == LEASE
    assert json.loads(requests[0].content) == body

    fields = {"level": "com menos denúncias que o mínimo na janela, só INSUFFICIENT é aceito"}
    rejecting, _ = api_with(lambda request: httpx.Response(
        400, json={"status": 400, "code": "VALIDATION_FAILED", "fields": fields}))
    with pytest.raises(ResultRejected) as error:
        rejecting.submit_result(job(), body)
    assert error.value.fields == fields


def test_failureIsReported():
    api, requests = api_with(lambda request: httpx.Response(200, json={"status": "PENDING"}))

    api.report_failure(job(), failure_for(FailureCode.MODEL_UNAVAILABLE))

    assert requests[0].url.path == f"/api/internal/analyses/{JOB_ID}/failure"
    assert json.loads(requests[0].content) == {
        "code": "MODEL_UNAVAILABLE", "message": "O modelo de IA não está disponível.", "retryable": True}


def ollama_with(handler) -> tuple[OllamaClient, list[httpx.Request]]:
    requests: list[httpx.Request] = []

    def record(request: httpx.Request) -> httpx.Response:
        requests.append(request)
        return handler(request)

    http = httpx.Client(transport=httpx.MockTransport(record), base_url="http://localhost:11434")
    return OllamaClient(http, model="qwen3:4b", temperature=0.2, think=False), requests


def test_chatSendsModelToolsAndOptions():
    reply = {"message": {"role": "assistant", "content": "", "tool_calls": [
        {"function": {"name": "get_region_summary", "arguments": {}}}]}}
    ollama, requests = ollama_with(lambda request: httpx.Response(200, json=reply))
    tools = [{"type": "function", "function": {"name": "get_region_summary"}}]

    message = ollama.chat([{"role": "user", "content": "oi"}], tools=tools, timeout=30)

    assert [(call.name, call.arguments) for call in message.tool_calls] == [("get_region_summary", {})]
    payload = json.loads(requests[0].content)
    assert requests[0].url.path == "/api/chat"
    assert payload["model"] == "qwen3:4b"
    assert payload["stream"] is False
    assert payload["think"] is False
    assert payload["options"] == {"temperature": 0.2}
    assert payload["tools"] == tools
    assert "format" not in payload


def test_chatWithFormatAndNoTools():
    reply = {"message": {"role": "assistant", "content": "{\"level\": \"LOW\"}"}}
    ollama, requests = ollama_with(lambda request: httpx.Response(200, json=reply))

    message = ollama.chat([], schema={"type": "object"}, timeout=30)

    assert message.content == "{\"level\": \"LOW\"}"
    assert message.tool_calls == []
    payload = json.loads(requests[0].content)
    assert payload["format"] == {"type": "object"}
    assert "tools" not in payload


@pytest.mark.parametrize(
    "response",
    [
        httpx.Response(404, json={"error": "model 'qwen3:4b' not found"}),
        httpx.Response(500, json={"error": "falha"}),
        httpx.Response(200, json={"sem": "mensagem"}),
    ],
)
def test_modelUnavailable(response):
    ollama, _ = ollama_with(lambda request: response)

    with pytest.raises(ModelUnavailable):
        ollama.chat([], timeout=30)


def test_modelUnreachableOrSlow():
    def refuse(request):
        raise httpx.ConnectError("recusada", request=request)

    def slow(request):
        raise httpx.ReadTimeout("lento", request=request)

    with pytest.raises(ModelUnavailable):
        ollama_with(refuse)[0].chat([], timeout=30)
    with pytest.raises(ModelTimeout):
        ollama_with(slow)[0].chat([], timeout=30)


def schema(name: str) -> dict:
    document = yaml.safe_load(OPENAPI.read_text(encoding="utf-8"))
    return document["components"]["schemas"][name]


def test_scn_rf09_27_claimAndToolModelsMatchTheContract():
    for name, model in [("AnalysisClaimResponse", ClaimedJob), ("AnalysisToolResponse", ToolResult)]:
        contract = schema(name)
        aliases = {field.alias or key for key, field in model.model_fields.items()}
        assert aliases == set(contract["properties"]), name
        assert set(contract["required"]) <= aliases, name


def test_scn_rf09_27_requestBodiesMatchTheContract():
    from denguard_agent.domain.result import AnalysisResult

    result = AnalysisResult.model_validate({
        "level": "LOW", "justification": "Poucas denúncias.",
        "evidence": [{"indicator": "Total", "value": 1, "sourceId": "current.total"}],
        "limitations": ["Experimental."], "recommendations": []})
    result_body = result.to_request("qwen3:4b", "v1")
    result_contract = schema("AnalysisResultRequest")
    assert set(result_body) == set(result_contract["properties"])
    assert set(result_body["evidence"][0]) == set(schema("EvidenceResponse")["properties"])
    assert result_contract["additionalProperties"] is False

    failure_body = failure_for(FailureCode.TIMEOUT).to_request()
    failure_contract = schema("AnalysisFailureRequest")
    assert set(failure_body) == set(failure_contract["properties"]) == set(failure_contract["required"])
    assert {code.value for code in FailureCode} == set(failure_contract["properties"]["code"]["enum"])

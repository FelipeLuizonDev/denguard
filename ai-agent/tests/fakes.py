"""Pontas simuladas para os testes do laço e do worker: API interna e Ollama em memória, por roteiro."""

from __future__ import annotations

import json
from decimal import Decimal

from denguard_agent.clients.denguard_api import ResultRejected
from denguard_agent.clients.ollama import ChatMessage, ToolCall
from denguard_agent.domain.contract import ClaimedJob, ToolResult

JOB_ID = "4c2a6f3e-0000-4000-8000-000000000001"
LEASE = "9b1d2c3e-0000-4000-8000-000000000002"
REGION = {"id": "00000000-0000-0000-0000-000000000001", "name": "Americana Sudoeste"}
WINDOW = {"days": 30, "start": "2026-11-05T12:00:00Z", "end": "2026-12-05T12:00:00Z",
          "previousStart": "2026-10-06T12:00:00Z"}
JUSTIFICATION = "Doze denúncias na janela, o dobro do período anterior, com 75% ainda abertas."

INDICATORS = {
    "region-summary": [("current.total", 12), ("current.registered", 9), ("open.now", 9), ("open.oldestDays", 20)],
    "compare-periods": [("current.total", 12), ("previous.total", 6), ("change.absolute", 6),
                        ("change.percent", 100.0)],
    "indicators": [("current.total", 12), ("previous.total", 6), ("current.pendingShare", 0.75)],
}


def claimed_job(expires: str = "2026-12-05T12:05:00Z") -> ClaimedJob:
    return ClaimedJob.model_validate({
        "id": JOB_ID, "leaseToken": LEASE, "leaseExpiresAt": expires, "attempt": 1, "region": REGION,
        "windowDays": 30, "windowStart": WINDOW["start"], "windowEnd": WINDOW["end"]})


def tool_json(route: str) -> dict:
    return {"region": REGION, "window": WINDOW,
            "indicators": [{"id": key, "value": value} for key, value in INDICATORS[route]]}


class FakeApi:
    """API interna em memória. `rejections` são respostas 400 do resultado, na ordem."""

    def __init__(self, jobs: list | None = None, rejections: list[dict] | None = None) -> None:
        self.jobs = list(jobs or [])
        self.rejections = list(rejections or [])
        self.tool_routes: list[str] = []
        self.results: list[dict] = []
        self.failures: list[dict] = []
        self.errors: dict[str, Exception] = {}

    def claim(self):
        if "claim" in self.errors:
            raise self.errors["claim"]
        if not self.jobs:
            return None
        item = self.jobs.pop(0)
        if isinstance(item, Exception):
            raise item
        return item

    def call_tool(self, job, route):
        if "tool" in self.errors:
            raise self.errors["tool"]
        self.tool_routes.append(route)
        return ToolResult.model_validate(tool_json(route))

    def submit_result(self, job, body):
        if "result" in self.errors:
            raise self.errors["result"]
        if self.rejections:
            raise ResultRejected(self.rejections.pop(0))
        self.results.append(body)

    def report_failure(self, job, failure):
        if "failure" in self.errors:
            raise self.errors["failure"]
        self.failures.append(failure.to_request())


class ScriptedOllama:
    """Modelo por roteiro: cada item é uma resposta (`ChatMessage`) ou uma exceção a levantar."""

    model = "qwen3:4b"

    def __init__(self, script: list) -> None:
        self.script = list(script)
        self.calls: list[dict] = []

    def chat(self, messages, tools=None, schema=None, timeout=60.0):
        self.calls.append({"messages": [dict(item) for item in messages], "tools": tools, "schema": schema,
                           "timeout": timeout})
        if not self.script:
            raise AssertionError("o modelo foi chamado mais vezes que o roteiro")
        item = self.script.pop(0)
        if isinstance(item, Exception):
            raise item
        return item


def calls(*names: str, arguments: object = None) -> ChatMessage:
    tool_calls = [ToolCall(name, {} if arguments is None else arguments) for name in names]
    raw = {"role": "assistant", "content": "",
           "tool_calls": [{"function": {"name": call.name, "arguments": call.arguments}} for call in tool_calls]}
    return ChatMessage(content="", tool_calls=tool_calls, raw=raw)


def final(**overrides) -> ChatMessage:
    body = {
        "level": "HIGH",
        "justification": JUSTIFICATION,
        "evidence": [
            {"indicator": "Denúncias na janela", "value": 12, "sourceId": "current.total"},
            {"indicator": "Variação", "value": 100.0, "sourceId": "change.percent"},
        ],
        "limitations": ["Classificação experimental baseada só em denúncias."],
        "recommendations": ["Priorizar a vistoria das denúncias abertas."],
    }
    body.update(overrides)
    return text(json.dumps(body, ensure_ascii=False))


def text(content: str) -> ChatMessage:
    return ChatMessage(content=content, tool_calls=[], raw={"role": "assistant", "content": content})


def seen(route: str) -> dict[str, Decimal]:
    return {key: Decimal(str(value)) for key, value in INDICATORS[route]}

"""Worker: fila, prazo, falhas e logs (SCN-RNF14-3 a 7, SCN-RF09-28)."""

import io
import json
import logging
import sys
from datetime import UTC, datetime

import httpx
import pytest

from denguard_agent.__main__ import main
from denguard_agent.agent.loop import AnalysisAgent
from denguard_agent.agent.prompt import PROMPT_VERSION
from denguard_agent.clients.denguard_api import ApiUnauthorized, ApiUnavailable, DenguardApiClient, LeaseLost
from denguard_agent.clients.ollama import ModelTimeout, ModelUnavailable, OllamaClient
from denguard_agent.logging_setup import JsonFormatter, setup_logging
from denguard_agent.worker.runner import Worker

from .fakes import JOB_ID, JUSTIFICATION, LEASE, FakeApi, ScriptedOllama, calls, claimed_job, final, text, tool_json

KEY = "chave-ficticia-do-worker-com-mais-de-32-caracteres"
NOW = datetime(2026, 12, 5, 12, 0, tzinfo=UTC)


class Clock:
    def __init__(self) -> None:
        self.monotonic = 1000.0

    def __call__(self) -> float:
        return self.monotonic


class Stop:
    """Evento de parada que encerra o ciclo depois de `after` esperas e guarda as durações pedidas."""

    def __init__(self, after: int) -> None:
        self.after = after
        self.waits: list[float] = []

    def is_set(self) -> bool:
        return len(self.waits) >= self.after

    def wait(self, seconds: float) -> bool:
        self.waits.append(seconds)
        return self.is_set()


def worker(api, ollama, budget=240.0, clock=None, rounds=5) -> Worker:
    clock = clock or Clock()
    agent = AnalysisAgent(api, ollama, max_rounds=rounds, monotonic=clock)
    return Worker(api, agent, time_budget=budget, poll_interval=5.0, monotonic=clock, now=lambda: NOW)


def test_scn_rnf14_3_modelUnavailableIsReportedAsRetryable():
    for error in [ModelUnavailable("recusada"), ModelUnavailable("500"), ModelUnavailable("404")]:
        api = FakeApi(jobs=[claimed_job()])

        assert worker(api, ScriptedOllama([error])).run_once() == "failed"
        assert api.failures == [{"code": "MODEL_UNAVAILABLE", "message": "O modelo de IA não está disponível.",
                                 "retryable": True}]


def test_scn_rnf14_4_deadlineIsTheSmallerOfBudgetAndLease():
    api = FakeApi(jobs=[claimed_job(expires="2026-12-05T12:05:00Z"), claimed_job(expires="2026-12-05T12:02:00Z")])
    ollama = ScriptedOllama([calls("compare_periods"), final(), calls("compare_periods"), final()])
    runner = worker(api, ollama, budget=240.0)

    runner.run_once()
    runner.run_once()

    assert ollama.calls[0]["timeout"] == 240.0
    assert ollama.calls[2]["timeout"] == 105.0


@pytest.mark.parametrize("error", [ModelTimeout(), "clock"])
def test_scn_rnf14_4_timeoutIsReportedAsRetryable(error):
    clock = Clock()
    api = FakeApi(jobs=[claimed_job()])
    if error == "clock":
        ollama = ScriptedOllama([calls("compare_periods")])
        original = ollama.chat

        def slow(*args, **kwargs):
            clock.monotonic += 500
            return original(*args, **kwargs)

        ollama.chat = slow
    else:
        ollama = ScriptedOllama([error])

    assert worker(api, ollama, clock=clock).run_once() == "failed"
    assert api.failures == [{"code": "TIMEOUT", "message": "A análise não terminou dentro do prazo.",
                             "retryable": True}]


def test_invalidOutputIsReportedAsRetryable():
    api = FakeApi(jobs=[claimed_job()])

    assert worker(api, ScriptedOllama([final(), text("nada")]), rounds=2).run_once() == "failed"
    assert api.failures[0]["code"] == "INVALID_OUTPUT"
    assert api.failures[0]["retryable"] is True


@pytest.mark.parametrize("where", ["tool", "result", "failure"])
def test_scn_rnf14_5_lostLeaseAbandonsTheJobSilently(where):
    api = FakeApi(jobs=[claimed_job()])
    api.errors[where] = LeaseLost("409")
    script = [ModelUnavailable("x")] if where == "failure" else [calls("compare_periods"), final()]

    assert worker(api, ScriptedOllama(script)).run_once() == "abandoned"
    assert api.failures == []
    assert api.results == []


def test_scn_rnf14_6_unexpectedErrorIsReportedWithoutDetails(caplog):
    api = FakeApi(jobs=[claimed_job()])

    with caplog.at_level(logging.INFO, logger="denguard_agent"):
        outcome = worker(api, ScriptedOllama([RuntimeError("segredo interno em /caminho/arquivo.py")])).run_once()

    assert outcome == "failed"
    assert api.failures == [{"code": "WORKER_ERROR", "message": "Erro interno do worker de IA.", "retryable": False}]
    assert "segredo interno" not in caplog.text
    assert "RuntimeError" in caplog.text


def test_scn_rnf14_7_emptyQueueWaitsThePollInterval():
    api = FakeApi(jobs=[claimed_job()])
    stop = Stop(after=2)

    worker(api, ScriptedOllama([calls("compare_periods"), final()])).run_forever(stop)

    assert len(api.results) == 1
    assert stop.waits == [5.0, 5.0]


def test_scn_rnf14_7_unreachableApiBacksOffUpTo60Seconds():
    api = FakeApi(jobs=[ApiUnavailable("x")] * 6)
    stop = Stop(after=7)

    worker(api, ScriptedOllama([])).run_forever(stop)

    assert stop.waits == [5.0, 10.0, 20.0, 40.0, 60.0, 60.0, 5.0]


def test_scn_rnf14_7_rejectedKeyStopsTheWorker():
    api = FakeApi(jobs=[ApiUnauthorized("401")])

    with pytest.raises(ApiUnauthorized):
        worker(api, ScriptedOllama([])).run_forever(Stop(after=10))


def test_scn_rnf14_7_unavailableApiWhileReportingDoesNotStopTheWorker():
    api = FakeApi(jobs=[claimed_job()])
    api.errors["failure"] = ApiUnavailable("x")

    assert worker(api, ScriptedOllama([ModelUnavailable("x")])).run_once() == "abandoned"


def http_world(model_script: list[dict], api_log: list[httpx.Request]):
    """API e Ollama simulados por `httpx.MockTransport`, para o caminho completo com os clientes reais."""
    claimed = {"done": False}

    def api_handler(request: httpx.Request) -> httpx.Response:
        api_log.append(request)
        if request.url.path.endswith("/claim"):
            if claimed["done"]:
                return httpx.Response(204)
            claimed["done"] = True
            return httpx.Response(200, json={
                "id": JOB_ID, "leaseToken": LEASE, "leaseExpiresAt": "2026-12-05T12:05:00Z", "attempt": 1,
                "region": {"id": "00000000-0000-0000-0000-000000000001", "name": "Americana Sudoeste"},
                "windowDays": 30, "windowStart": "2026-11-05T12:00:00Z", "windowEnd": "2026-12-05T12:00:00Z"})
        if "/tools/" in request.url.path:
            return httpx.Response(200, json=tool_json(request.url.path.rsplit("/", 1)[1]))
        return httpx.Response(200, json={"status": "COMPLETED"})

    def ollama_handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(200, json={"message": model_script.pop(0)})

    api = DenguardApiClient(httpx.Client(transport=httpx.MockTransport(api_handler), base_url="http://localhost"),
                            KEY)
    ollama = OllamaClient(httpx.Client(transport=httpx.MockTransport(ollama_handler), base_url="http://localhost"),
                          model="qwen3:4b", temperature=0.2, think=False)
    return api, ollama


def test_scn_rf09_28_logsCarryOutcomeButNoSecretsOrModelText(caplog):
    answer = final().content
    script = [
        {"role": "assistant", "content": "",
         "tool_calls": [{"function": {"name": "compare_periods", "arguments": {}}}]},
        {"role": "assistant", "content": "<think>raciocínio privado</think>" + answer},
    ]
    requests: list[httpx.Request] = []
    api, ollama = http_world(script, requests)
    runner = worker(api, ollama)

    with caplog.at_level(logging.DEBUG):
        assert runner.run_once() == "completed"
        failing = worker(FakeApi(jobs=[claimed_job()]), ScriptedOllama([ModelUnavailable("x")]))
        assert failing.run_once() == "failed"

    logs = caplog.text
    assert JOB_ID in logs
    assert "tentativa=1" in logs
    assert "concluída" in logs
    assert "MODEL_UNAVAILABLE" in logs
    for secret in [KEY, LEASE, JUSTIFICATION, "raciocínio privado", "Você é o assistente", "current.total"]:
        assert secret not in logs, secret
    assert requests[-1].url.path.endswith("/result")
    assert json.loads(requests[-1].content)["promptVersion"] == PROMPT_VERSION


def test_jsonLogFormatterWritesOneObjectPerLine():
    record = logging.LogRecord("denguard_agent", logging.INFO, __file__, 1, "Job %s", ("abc",), None)

    data = json.loads(JsonFormatter().format(record))

    assert data["message"] == "Job abc"
    assert data["level"] == "INFO"
    assert data["logger"] == "denguard_agent"
    assert "timestamp" in data


def test_logsAreWrittenInUtf8EvenOnALegacyConsole(monkeypatch):
    # No Windows o stderr redirecionado usa cp1252; o log tem de sair em UTF-8 mesmo assim.
    raw = io.BytesIO()
    legacy = io.TextIOWrapper(raw, encoding="cp1252")
    monkeypatch.setattr(sys, "stderr", legacy)
    root = logging.getLogger()
    saved_handlers, saved_level = root.handlers[:], root.level
    try:
        setup_logging("text")
        logging.getLogger("denguard_agent").info("Análise concluída")
        sys.stderr.flush()
    finally:
        root.handlers[:] = saved_handlers
        root.setLevel(saved_level)

    assert "Análise concluída" in raw.getvalue().decode("utf-8")

def test_mainStopsWithClearErrorOnInvalidConfig(capsys, monkeypatch):
    monkeypatch.delenv("WORKER_KEY", raising=False)

    assert main([]) == 2
    assert "WORKER_KEY" in capsys.readouterr().err

"""Ciclo do worker (ADR 0007): pega jobs, define o prazo, traduz erros em falhas e nunca para por um job ruim."""

from __future__ import annotations

import logging
import time
from collections.abc import Callable
from datetime import UTC, datetime
from typing import Protocol

from denguard_agent.agent.loop import AgentReport, AnalysisAgent, AnalysisTimeout, InvalidOutput
from denguard_agent.clients.denguard_api import ApiUnauthorized, ApiUnavailable, DenguardApiClient, LeaseLost
from denguard_agent.clients.ollama import ModelTimeout, ModelUnavailable
from denguard_agent.domain.contract import ClaimedJob
from denguard_agent.domain.failure import FailureCode, failure_for

log = logging.getLogger("denguard_agent.worker")

LEASE_MARGIN = 15.0
BACKOFF_START = 5.0
BACKOFF_MAX = 60.0


class StopSignal(Protocol):
    def is_set(self) -> bool: ...

    def wait(self, timeout: float) -> bool: ...


class Worker:
    def __init__(self, api: DenguardApiClient, agent: AnalysisAgent, time_budget: float, poll_interval: float,
                 monotonic: Callable[[], float] = time.monotonic,
                 now: Callable[[], datetime] = lambda: datetime.now(UTC)) -> None:
        self._api = api
        self._agent = agent
        self._time_budget = time_budget
        self._poll_interval = poll_interval
        self._monotonic = monotonic
        self._now = now

    def run_forever(self, stop: StopSignal) -> None:
        """Um job por vez até `stop`. API fora do ar: espera crescente até 60 s. Chave recusada: encerra."""
        backoff = BACKOFF_START
        while not stop.is_set():
            try:
                outcome = self.run_once()
            except ApiUnavailable:
                log.warning("API indisponível; nova tentativa em %.0f s", backoff)
                stop.wait(backoff)
                backoff = min(backoff * 2, BACKOFF_MAX)
                continue
            backoff = BACKOFF_START
            if outcome == "idle":
                stop.wait(self._poll_interval)

    def run_once(self) -> str:
        """Pega e processa um job. Devolve `idle`, `completed`, `failed` ou `abandoned`."""
        job = self._api.claim()
        if job is None:
            return "idle"
        return self._process(job)

    def _process(self, job: ClaimedJob) -> str:
        started = self._monotonic()
        lease_left = (job.lease_expires_at - self._now()).total_seconds() - LEASE_MARGIN
        deadline = started + min(self._time_budget, lease_left)
        report = AgentReport()
        log.info("Análise recebida: id=%s região=%s tentativa=%s", job.id, job.region.id, job.attempt)
        try:
            self._agent.run(job, deadline, report)
        except ApiUnauthorized:
            raise
        except LeaseLost:
            return self._abandon(job, "lease perdido ou job inexistente")
        except ApiUnavailable:
            return self._abandon(job, "API indisponível")
        except ModelUnavailable:
            return self._fail(job, FailureCode.MODEL_UNAVAILABLE, report, started)
        except (ModelTimeout, AnalysisTimeout):
            return self._fail(job, FailureCode.TIMEOUT, report, started)
        except InvalidOutput:
            return self._fail(job, FailureCode.INVALID_OUTPUT, report, started)
        except Exception as error:  # noqa: BLE001 - qualquer outro erro vira WORKER_ERROR, sem derrubar o worker
            log.error("Erro inesperado na análise: id=%s erro=%s", job.id, type(error).__name__)
            return self._fail(job, FailureCode.WORKER_ERROR, report, started)
        log.info("Análise concluída: id=%s nível=%s rodadas=%s ferramentas=%s duração=%.1fs", job.id, report.level,
                 report.rounds, ",".join(report.tools), self._monotonic() - started)
        return "completed"

    def _fail(self, job: ClaimedJob, code: FailureCode, report: AgentReport, started: float) -> str:
        failure = failure_for(code)
        try:
            self._api.report_failure(job, failure)
        except ApiUnauthorized:
            raise
        except LeaseLost:
            return self._abandon(job, "lease perdido ao relatar falha")
        except ApiUnavailable:
            return self._abandon(job, "API indisponível ao relatar falha")
        log.warning("Análise com falha: id=%s código=%s retryable=%s rodadas=%s duração=%.1fs", job.id, code.value,
                    failure.retryable, report.rounds, self._monotonic() - started)
        return "failed"

    def _abandon(self, job: ClaimedJob, reason: str) -> str:
        log.warning("Análise abandonada: id=%s motivo=%s", job.id, reason)
        return "abandoned"

"""Lote da avaliação: roda o laço real do agente sobre cada fixture, N vezes, e registra cada execução."""

from __future__ import annotations

import time
from collections.abc import Callable, Sequence
from dataclasses import dataclass, field
from enum import StrEnum

from denguard_agent.agent.loop import AgentReport, AnalysisAgent, AnalysisTimeout, InvalidOutput
from denguard_agent.clients.ollama import ModelTimeout, ModelUnavailable, OllamaClient
from denguard_agent.evaluation.fixture_api import FixtureApi
from denguard_agent.evaluation.fixtures import Fixture

MAX_UNAVAILABLE = 3
# Termos de "confiança" ou "probabilidade" inventadas, proibidos no resultado (CLAUDE.md §5).
FORBIDDEN_TERMS = ("confiança", "probabilidade")
GRADED = {"LOW": 0, "MODERATE": 1, "HIGH": 2}


class Outcome(StrEnum):
    COMPLETED = "COMPLETED"
    INVALID_OUTPUT = "INVALID_OUTPUT"
    TIMEOUT = "TIMEOUT"
    MODEL_UNAVAILABLE = "MODEL_UNAVAILABLE"


@dataclass(frozen=True)
class RunRecord:
    """Uma execução de uma fixture. `result` é o corpo aceito, com o texto do modelo; só vai ao `results.json`."""

    fixture: str
    run: int
    prompt_version: str
    model: str
    outcome: Outcome
    expected_level: str
    level: str | None
    distance: int | None
    severe: bool
    rounds: int
    tools: list[str]
    corrections: int
    seconds: float
    evidence_count: int
    flags: list[str]
    result: dict | None = field(default=None, repr=False)

    @classmethod
    def build(cls, *, fixture: str, run: int, prompt_version: str, model: str, outcome: Outcome,
              expected_level: str, level: str | None, rounds: int, tools: list[str], corrections: int,
              seconds: float, result: dict | None, flags: list[str]) -> RunRecord:
        distance, severe = compare_levels(level, expected_level)
        evidence = (result or {}).get("evidence") or []
        return cls(fixture, run, prompt_version, model, outcome, expected_level, level, distance, severe, rounds,
                   list(tools), corrections, round(seconds, 1), len(evidence), list(flags), result)

    def to_json(self) -> dict:
        return {"fixture": self.fixture, "run": self.run, "promptVersion": self.prompt_version,
                "model": self.model, "outcome": self.outcome.value, "level": self.level,
                "expectedLevel": self.expected_level, "distance": self.distance, "severe": self.severe,
                "rounds": self.rounds, "tools": self.tools, "corrections": self.corrections,
                "seconds": self.seconds, "evidenceCount": self.evidence_count, "flags": self.flags,
                "result": self.result}


@dataclass(frozen=True)
class Evaluation:
    records: list[RunRecord]
    aborted: bool


def compare_levels(level: str | None, expected: str) -> tuple[int | None, bool]:
    """Distância em degraus entre níveis graduados; `INSUFFICIENT` trocado, ou LOW contra HIGH, é erro grave."""
    if level is None:
        return None, False
    if level == expected:
        return 0, False
    if level in GRADED and expected in GRADED:
        distance = abs(GRADED[level] - GRADED[expected])
        return distance, distance >= 2
    return None, True


def forbidden_terms(result: dict | None) -> list[str]:
    if not result:
        return []
    parts = [str(result.get("justification") or ""), *map(str, result.get("limitations") or []),
             *map(str, result.get("recommendations") or [])]
    content = " ".join(parts).lower()
    return [term for term in FORBIDDEN_TERMS if term in content]


def evaluate(fixtures: Sequence[Fixture], repeat: int, ollama: OllamaClient, *, prompt_version: str,
             max_rounds: int, time_budget: float, monotonic: Callable[[], float] = time.monotonic,
             on_record: Callable[[RunRecord], None] | None = None) -> Evaluation:
    """Execução por execução (todas as fixtures da 1ª, depois da 2ª...). Falhas são registradas e o lote segue;
    `MAX_UNAVAILABLE` modelos indisponíveis seguidos interrompem, devolvendo o parcial."""
    records: list[RunRecord] = []
    unavailable = 0
    for run in range(1, repeat + 1):
        for fixture in fixtures:
            record = _run_one(fixture, run, ollama, prompt_version, max_rounds, time_budget, monotonic)
            records.append(record)
            if on_record:
                on_record(record)
            unavailable = unavailable + 1 if record.outcome == Outcome.MODEL_UNAVAILABLE else 0
            if unavailable >= MAX_UNAVAILABLE:
                return Evaluation(records, aborted=True)
    return Evaluation(records, aborted=False)


def _run_one(fixture: Fixture, run: int, ollama: OllamaClient, prompt_version: str, max_rounds: int,
             time_budget: float, monotonic: Callable[[], float]) -> RunRecord:
    api = FixtureApi(fixture)
    agent = AnalysisAgent(api, ollama, max_rounds, prompt_version=prompt_version, monotonic=monotonic)
    report = AgentReport()
    started = monotonic()
    try:
        agent.run(api.job(run), started + time_budget, report)
        outcome = Outcome.COMPLETED
    except InvalidOutput:
        outcome = Outcome.INVALID_OUTPUT
    except (ModelTimeout, AnalysisTimeout):
        outcome = Outcome.TIMEOUT
    except ModelUnavailable:
        outcome = Outcome.MODEL_UNAVAILABLE
    seconds = monotonic() - started
    result = api.results[-1] if outcome == Outcome.COMPLETED and api.results else None
    return RunRecord.build(fixture=fixture.id, run=run, prompt_version=prompt_version, model=ollama.model,
                           outcome=outcome, expected_level=fixture.expected_level.value,
                           level=report.level if result else None, rounds=report.rounds, tools=report.tools,
                           corrections=report.corrections, seconds=seconds, result=result,
                           flags=forbidden_terms(result))

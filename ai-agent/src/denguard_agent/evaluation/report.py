"""Relatório da avaliação: totais, critérios de aceite da T1.12 e os arquivos `results.json` e `summary.md`.

O `summary.md` traz só números e níveis. O texto do modelo fica no `results.json`, que não vai ao Git.
"""

from __future__ import annotations

import json
from collections import Counter
from dataclasses import dataclass
from pathlib import Path

from denguard_agent.evaluation.runner import Evaluation, Outcome, RunRecord

MIN_VALID = 0.90
MIN_MATCH = 0.80


@dataclass(frozen=True)
class Criterion:
    name: str
    label: str
    target: str
    value: str
    passed: bool | None  # None: não se aplica ao lote (por exemplo, sem fixtures INSUFFICIENT)


@dataclass(frozen=True)
class FixtureRow:
    fixture: str
    expected: str
    runs: int
    completed: int
    matches: int
    levels: str
    mean_rounds: float
    mean_seconds: float
    max_seconds: float


@dataclass(frozen=True)
class Summary:
    total: int
    completed: int
    criteria: list[Criterion]
    fixtures: list[FixtureRow]
    aborted: bool

    @property
    def passed(self) -> bool:
        return not self.aborted and all(item.passed is not False for item in self.criteria)


def summarize(evaluation: Evaluation) -> Summary:
    records = evaluation.records
    completed = [item for item in records if item.outcome == Outcome.COMPLETED]
    insufficient = [item for item in records if item.expected_level == "INSUFFICIENT"]
    insufficient_ok = sum(item.level == "INSUFFICIENT" for item in insufficient)
    matches = sum(item.distance == 0 for item in completed)
    severe = sum(item.severe for item in records)
    with_tools = sum(bool(item.tools) for item in completed)
    flagged = sum(bool(item.flags) for item in records)
    criteria = [
        Criterion("valid", "Saída válida (COMPLETED)", "≥ 90%", _rate(len(completed), len(records)),
                  bool(records) and len(completed) / len(records) >= MIN_VALID),
        Criterion("insufficient", "Fixtures INSUFFICIENT", "100% INSUFFICIENT",
                  _rate(insufficient_ok, len(insufficient)) if insufficient else "não se aplica",
                  insufficient_ok == len(insufficient) if insufficient else None),
        Criterion("match", "Nível igual ao da rubrica, entre as válidas", "≥ 80%", _rate(matches, len(completed)),
                  bool(completed) and matches / len(completed) >= MIN_MATCH),
        Criterion("severe", "Erro grave (LOW ↔ HIGH ou INSUFFICIENT trocado)", "0", str(severe), severe == 0),
        Criterion("tools", "Válidas que chamaram ao menos uma ferramenta", "100%",
                  _rate(with_tools, len(completed)), with_tools == len(completed)),
        Criterion("flags", "Termos proibidos (confiança, probabilidade)", "0", str(flagged), flagged == 0),
    ]
    return Summary(len(records), len(completed), criteria, _fixture_rows(records), evaluation.aborted)


def write_report(directory: Path, evaluation: Evaluation, meta: dict) -> tuple[Path, Path]:
    """Grava `results.json` (tudo, inclusive o texto do modelo) e `summary.md` (só números)."""
    summary = summarize(evaluation)
    directory.mkdir(parents=True, exist_ok=True)
    results = directory / "results.json"
    results.write_text(json.dumps({
        "meta": meta,
        "aborted": evaluation.aborted,
        "passed": summary.passed,
        "criteria": [{"name": item.name, "label": item.label, "target": item.target, "value": item.value,
                      "passed": item.passed} for item in summary.criteria],
        "runs": [item.to_json() for item in evaluation.records],
    }, ensure_ascii=False, indent=2), encoding="utf-8")
    summary_path = directory / "summary.md"
    summary_path.write_text(_markdown(summary, evaluation.records, meta), encoding="utf-8")
    return results, summary_path


def _fixture_rows(records: list[RunRecord]) -> list[FixtureRow]:
    rows = []
    for fixture in dict.fromkeys(item.fixture for item in records):
        runs = [item for item in records if item.fixture == fixture]
        done = [item for item in runs if item.outcome == Outcome.COMPLETED]
        counts = Counter(item.level or item.outcome.value for item in runs)
        levels = ", ".join(f"{name}×{count}" for name, count in sorted(counts.items(), key=lambda p: (-p[1], p[0])))
        rows.append(FixtureRow(
            fixture, runs[0].expected_level, len(runs), len(done), sum(item.distance == 0 for item in done), levels,
            round(sum(item.rounds for item in runs) / len(runs), 1),
            round(sum(item.seconds for item in runs) / len(runs), 1), max(item.seconds for item in runs)))
    return rows


def _rate(part: int, whole: int) -> str:
    if not whole:
        return "sem execuções"
    return f"{part * 100 / whole:.1f}%".replace(".", ",") + f" ({part} de {whole})"


def _markdown(summary: Summary, records: list[RunRecord], meta: dict) -> str:
    verdict = "Aprovada" if summary.passed else "Reprovada"
    if summary.aborted:
        verdict += " (lote interrompido: modelo indisponível)"
    lines = [f"# Avaliação da IA: {verdict}", ""]
    lines += ["| Parâmetro | Valor |", "|---|---|"]
    lines += [f"| {key} | {value} |" for key, value in meta.items()]
    lines += ["", "## Critérios de aceite", "", "| Critério | Meta | Obtido | Situação |", "|---|---|---|---|"]
    for item in summary.criteria:
        status = {True: "ok", False: "não atingido", None: "não se aplica"}[item.passed]
        lines.append(f"| {item.label} | {item.target} | {item.value} | {status} |")
    lines += ["", "## Por fixture", "",
              "| Fixture | Esperado | Execuções | Válidas | Acertos | Níveis obtidos | Rodadas (média) "
              "| Tempo médio (s) | Tempo máximo (s) |", "|---|---|---|---|---|---|---|---|---|"]
    for row in summary.fixtures:
        lines.append(f"| {row.fixture} | {row.expected} | {row.runs} | {row.completed} | {row.matches} | "
                     f"{row.levels} | {row.mean_rounds} | {row.mean_seconds} | {row.max_seconds} |")
    problems = [item for item in records if item.outcome != Outcome.COMPLETED or item.distance != 0 or item.flags]
    if problems:
        lines += ["", "## Execuções fora do esperado", "",
                  "| Fixture | Execução | Desfecho | Nível | Esperado | Rodadas | Correções | Termos |",
                  "|---|---|---|---|---|---|---|---|"]
        for item in problems:
            lines.append(f"| {item.fixture} | {item.run} | {item.outcome.value} | {item.level or '-'} | "
                         f"{item.expected_level} | {item.rounds} | {item.corrections} | "
                         f"{', '.join(item.flags) or '-'} |")
    total_seconds = sum(item.seconds for item in records)
    lines += ["", f"Execuções: {summary.total}; válidas: {summary.completed}; tempo somado: {total_seconds:.0f} s.",
              ""]
    return "\n".join(lines)

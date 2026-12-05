"""Lote da avaliação (SCN-RF09-34), relatório (SCN-RF09-35) e linha de comando (SCN-RF09-36)."""

import dataclasses
import json
import logging

import pytest

from denguard_agent.agent.prompt import load_prompt
from denguard_agent.clients.ollama import ModelTimeout, ModelUnavailable
from denguard_agent.evaluation.__main__ import main
from denguard_agent.evaluation.fixtures import load_fixtures
from denguard_agent.evaluation.report import summarize, write_report
from denguard_agent.evaluation.runner import Evaluation, Outcome, RunRecord, evaluate

from .fakes import ScriptedOllama, calls, text

TOTALS = {"no-data": 0, "few-reports": 2, "growth": 12, "decline": 4, "pending-backlog": 8,
          "mostly-dismissed": 7, "stable": 7}
EXPECTED = {"no-data": "INSUFFICIENT", "few-reports": "INSUFFICIENT", "growth": "HIGH", "decline": "LOW",
            "pending-backlog": "HIGH", "mostly-dismissed": "LOW", "stable": "MODERATE"}
SECRET_JUSTIFICATION = "Texto livre do modelo que não vai ao resumo."


def answer(fixture_id: str, level: str, justification: str = SECRET_JUSTIFICATION):
    evidence = [] if level == "INSUFFICIENT" else [
        {"indicator": "Denúncias na janela", "value": TOTALS[fixture_id], "sourceId": "current.total"}]
    return text(json.dumps({"level": level, "justification": justification, "evidence": evidence,
                            "limitations": ["Classificação experimental baseada em denúncias."],
                            "recommendations": ["Acompanhar a região."]}, ensure_ascii=False))


def run_of(fixture_id: str, level: str | None = None, **overrides) -> list:
    """Roteiro de uma execução: chama uma ferramenta e responde o nível (por padrão, o esperado)."""
    return [calls("get_indicators"), answer(fixture_id, level or EXPECTED[fixture_id], **overrides)]


@pytest.fixture(autouse=True)
def restore_logging():
    """A linha de comando configura o log raiz; cada teste devolve o estado anterior."""
    root = logging.getLogger()
    handlers, level = root.handlers[:], root.level
    yield
    root.handlers[:] = handlers
    root.setLevel(level)


class StepClock:
    def __init__(self) -> None:
        self.now = 1000.0

    def __call__(self) -> float:
        self.now += 10.0
        return self.now


def run_evaluation(ids, script, repeat=1, max_rounds=5):
    ollama = ScriptedOllama(script)
    evaluation = evaluate(load_fixtures(ids), repeat, ollama, prompt_version="v1", max_rounds=max_rounds,
                          time_budget=240, monotonic=StepClock())
    return evaluation, ollama


def record(fixture: str, level: str | None, outcome: Outcome = Outcome.COMPLETED, run: int = 1,
           tools: list[str] | None = None, flags: list[str] | None = None) -> RunRecord:
    return RunRecord.build(fixture=fixture, run=run, prompt_version="v2", model="qwen3:4b-instruct",
                           outcome=outcome, expected_level=EXPECTED[fixture], level=level,
                           rounds=2 if level else 1, tools=["get_indicators"] if tools is None else tools,
                           corrections=0, seconds=100.0, result=None, flags=flags or [])


def full_batch(**changes) -> list[RunRecord]:
    """7 fixtures x 3 execuções, todas certas; `changes` troca execuções por (fixture, run)."""
    records = []
    for run in (1, 2, 3):
        for fixture in EXPECTED:
            key = f"{fixture}_{run}".replace("-", "_")
            records.append(changes.get(key, record(fixture, EXPECTED[fixture], run=run)))
    return records


def criterion(summary, name):
    return next(item for item in summary.criteria if item.name == name)


# SCN-RF09-34 ------------------------------------------------------------------------------------------------


def test_scn_rf09_34_runsEveryFixtureNTimesRunByRun():
    evaluation, _ = run_evaluation(["no-data", "growth"], run_of("no-data") + run_of("growth")
                                   + run_of("no-data") + run_of("growth"), repeat=2)

    assert not evaluation.aborted
    assert [(item.fixture, item.run) for item in evaluation.records] == [
        ("no-data", 1), ("growth", 1), ("no-data", 2), ("growth", 2)]
    growth = evaluation.records[1]
    assert growth.outcome == Outcome.COMPLETED
    assert (growth.level, growth.expected_level, growth.distance, growth.severe) == ("HIGH", "HIGH", 0, False)
    assert growth.tools == ["get_indicators"]
    assert (growth.rounds, growth.corrections, growth.evidence_count) == (2, 0, 1)
    assert (growth.prompt_version, growth.model) == ("v1", "qwen3:4b")
    assert growth.seconds > 0
    assert growth.result["level"] == "HIGH"


def test_scn_rf09_34_failuresAreRecordedAndTheBatchContinues():
    script = ([calls("get_indicators"), text("não sei")]  # growth: sem JSON nas 2 rodadas
              + [ModelTimeout()]  # decline
              + run_of("stable"))
    evaluation, _ = run_evaluation(["growth", "decline", "stable"], script, max_rounds=2)

    assert [item.outcome for item in evaluation.records] == [
        Outcome.INVALID_OUTPUT, Outcome.TIMEOUT, Outcome.COMPLETED]
    assert evaluation.records[0].level is None and evaluation.records[0].rounds == 2
    assert evaluation.records[0].severe is False
    assert not evaluation.aborted


def test_scn_rf09_34_threeModelUnavailableInARowStopTheBatch():
    script = run_of("no-data") + [ModelUnavailable("x")] * 3
    evaluation, ollama = run_evaluation(["no-data", "growth", "decline", "stable"], script)

    assert evaluation.aborted
    assert [item.outcome for item in evaluation.records] == [Outcome.COMPLETED] + [Outcome.MODEL_UNAVAILABLE] * 3
    assert not ollama.script


def test_scn_rf09_34_unavailableCounterResetsAfterASuccess():
    script = [ModelUnavailable("x")] * 2 + run_of("decline") + [ModelUnavailable("x")] * 2
    evaluation, _ = run_evaluation(["no-data", "growth", "decline", "stable", "few-reports"], script)

    assert not evaluation.aborted
    assert len(evaluation.records) == 5


def test_scn_rf09_34_distanceSevereErrorsAndCorrections():
    script = (run_of("growth", "LOW") + run_of("decline", "MODERATE") + run_of("stable", "INSUFFICIENT")
              + [calls("get_indicators"), answer("few-reports", "HIGH"), answer("few-reports", "INSUFFICIENT")])
    evaluation, _ = run_evaluation(["growth", "decline", "stable", "few-reports"], script)
    growth, decline, stable, few = evaluation.records

    assert (growth.distance, growth.severe) == (2, True)
    assert (decline.distance, decline.severe) == (1, False)
    assert (stable.distance, stable.severe) == (None, True)
    assert (few.level, few.distance, few.corrections, few.rounds) == ("INSUFFICIENT", 0, 1, 3)


def test_scn_rf09_34_forbiddenTermsAreFlagged():
    script = run_of("growth", justification="Nível alto, com confiança de 80% e alta Probabilidade de surto.")
    evaluation, _ = run_evaluation(["growth"], script)

    assert evaluation.records[0].flags == ["confiança", "probabilidade"]


# SCN-RF09-35 ------------------------------------------------------------------------------------------------


def test_scn_rf09_35_perfectBatchPassesEveryCriterion():
    summary = summarize(Evaluation(full_batch(), aborted=False))

    assert summary.total == 21 and summary.completed == 21
    assert all(item.passed for item in summary.criteria)
    assert summary.passed
    growth = next(row for row in summary.fixtures if row.fixture == "growth")
    assert (growth.runs, growth.completed, growth.matches, growth.levels) == (3, 3, 3, "HIGH×3")
    assert (growth.mean_rounds, growth.mean_seconds, growth.max_seconds) == (2.0, 100.0, 100.0)


def test_scn_rf09_35_validOutputThreshold():
    two_failures = full_batch(growth_1=record("growth", None, Outcome.TIMEOUT),
                              stable_2=record("stable", None, Outcome.INVALID_OUTPUT, run=2))
    three = two_failures[:]
    three[3] = record("decline", None, Outcome.INVALID_OUTPUT)

    assert criterion(summarize(Evaluation(two_failures, False)), "valid").passed  # 19/21 = 90,5%
    assert not criterion(summarize(Evaluation(three, False)), "valid").passed  # 18/21 = 85,7%


def test_scn_rf09_35_insufficientFixturesMustAlwaysBeInsufficient():
    batch = full_batch(few_reports_2=record("few-reports", None, Outcome.TIMEOUT, run=2))

    summary = summarize(Evaluation(batch, False))

    assert not criterion(summary, "insufficient").passed
    assert not summary.passed


def test_scn_rf09_35_matchRateCountsOnlyCompletedRuns():
    four_off = full_batch(stable_1=record("stable", "LOW"), stable_2=record("stable", "HIGH", run=2),
                          decline_1=record("decline", "MODERATE"), growth_3=record("growth", "MODERATE", run=3))
    five_off = full_batch(stable_1=record("stable", "LOW"), stable_2=record("stable", "HIGH", run=2),
                          decline_1=record("decline", "MODERATE"), growth_3=record("growth", "MODERATE", run=3),
                          stable_3=record("stable", "LOW", run=3))

    assert criterion(summarize(Evaluation(four_off, False)), "match").passed  # 17/21 = 81,0%
    assert not criterion(summarize(Evaluation(five_off, False)), "match").passed  # 16/21 = 76,2%


@pytest.mark.parametrize(("change", "name"), [
    ({"growth_1": record("growth", "LOW")}, "severe"),
    ({"decline_1": record("decline", "INSUFFICIENT")}, "severe"),
    ({"stable_1": record("stable", "MODERATE", tools=[])}, "tools"),
    ({"stable_1": record("stable", "MODERATE", flags=["confiança"])}, "flags"),
])
def test_scn_rf09_35_zeroToleranceCriteria(change, name):
    summary = summarize(Evaluation(full_batch(**change), False))

    assert not criterion(summary, name).passed
    assert not summary.passed


def test_scn_rf09_35_abortedBatchNeverPasses():
    assert not summarize(Evaluation(full_batch(), aborted=True)).passed


def test_scn_rf09_35_subsetWithoutInsufficientFixturesSkipsThatCriterion():
    summary = summarize(Evaluation([record("growth", "HIGH")], False))

    assert criterion(summary, "insufficient").passed is None
    assert summary.passed


def test_scn_rf09_35_writesResultsAndSummaryWithoutPromptOrModelText(tmp_path):
    batch = full_batch(growth_1=record("growth", "MODERATE"))
    batch[0] = dataclasses.replace(batch[0], result={"justification": SECRET_JUSTIFICATION})
    meta = {"model": "qwen3:4b-instruct", "promptVersion": "v2", "repeat": 3}

    results, summary_path = write_report(tmp_path / "out", Evaluation(batch, False), meta)

    data = json.loads(results.read_text(encoding="utf-8"))
    assert data["meta"] == meta and data["aborted"] is False and len(data["runs"]) == 21
    assert data["runs"][0]["fixture"] == "no-data" and data["runs"][0]["expectedLevel"] == "INSUFFICIENT"
    assert {item["name"] for item in data["criteria"]} == {"valid", "insufficient", "match", "severe", "tools",
                                                           "flags"}
    summary = summary_path.read_text(encoding="utf-8")
    for fragment in ["qwen3:4b-instruct", "v2", "growth", "HIGH×2, MODERATE×1", "95,2%", "Aprovada"]:
        assert fragment in summary, fragment
    assert SECRET_JUSTIFICATION not in summary
    for version in ("v1", "v2"):
        assert load_prompt(version)[:80] not in summary
        assert load_prompt(version)[:80] not in results.read_text(encoding="utf-8")


# SCN-RF09-36 ------------------------------------------------------------------------------------------------


@pytest.mark.parametrize("argv", [
    ["--repeat", "0"], ["--repeat", "11"], ["--repeat", "x"], ["--prompt", "v9"], ["--fixtures", "nao-existe"],
    ["--desconhecida"],
])
def test_scn_rf09_36_invalidArgumentsExitWith2(argv, tmp_path, capsys):
    assert main(argv + ["--output", str(tmp_path)], env={}, ollama=ScriptedOllama([])) == 2
    assert capsys.readouterr().err


def test_scn_rf09_36_invalidConfigExitsWith2(tmp_path, capsys):
    code = main(["--output", str(tmp_path)], env={"OLLAMA_URL": "http://example.com", "ANALYSIS_MAX_ROUNDS": "1"})

    assert code == 2
    err = capsys.readouterr().err
    assert "OLLAMA_URL" in err and "ANALYSIS_MAX_ROUNDS" in err


def test_scn_rf09_36_runsWithoutWorkerKeyAndWritesTheReport(tmp_path):
    out = tmp_path / "out"
    code = main(["--repeat", "1", "--fixtures", "no-data,growth", "--prompt", "v1", "--output", str(out)], env={},
                ollama=ScriptedOllama(run_of("no-data") + run_of("growth")))

    assert code == 0
    data = json.loads((out / "results.json").read_text(encoding="utf-8"))
    assert [item["fixture"] for item in data["runs"]] == ["no-data", "growth"]
    assert data["meta"]["promptVersion"] == "v1" and data["meta"]["repeat"] == 1
    assert (out / "summary.md").is_file()


def test_scn_rf09_36_unmetCriteriaExitWith1(tmp_path):
    code = main(["--repeat", "1", "--fixtures", "growth", "--output", str(tmp_path)], env={},
                ollama=ScriptedOllama(run_of("growth", "LOW")))

    assert code == 1


def test_scn_rf09_36_abortedBatchExitsWith3AndKeepsThePartial(tmp_path):
    code = main(["--repeat", "1", "--output", str(tmp_path)], env={},
                ollama=ScriptedOllama([ModelUnavailable("x")] * 3))

    assert code == 3
    data = json.loads((tmp_path / "results.json").read_text(encoding="utf-8"))
    assert data["aborted"] is True and len(data["runs"]) == 3

"""API de fixture: fatias das ferramentas (SCN-RF09-32) e regra mínima do backend reproduzida (SCN-RF09-33)."""

import json
import time
from datetime import timedelta

import pytest

from denguard_agent.agent.loop import AgentReport, AnalysisAgent
from denguard_agent.clients.denguard_api import ResultRejected
from denguard_agent.evaluation.fixture_api import FixtureApi
from denguard_agent.evaluation.fixtures import load_fixtures

from .fakes import ScriptedOllama, calls, text

SUMMARY_IDS = ["current.total", "current.registered", "current.underReview", "current.inProgress",
               "current.resolved", "current.dismissed", "open.now", "open.oldestDays"]
COMPARE_IDS = ["current.total", "previous.total", "change.absolute", "change.percent"]


def fixture(fixture_id: str):
    return load_fixtures([fixture_id])[0]


def answer(level: str, evidence: list[dict]) -> str:
    return json.dumps({"level": level, "justification": "Justificativa de teste.", "evidence": evidence,
                       "limitations": ["Classificação experimental baseada em denúncias."],
                       "recommendations": []}, ensure_ascii=False)


# SCN-RF09-32 ------------------------------------------------------------------------------------------------


@pytest.mark.parametrize(("route", "ids"), [
    ("region-summary", SUMMARY_IDS),
    ("compare-periods", COMPARE_IDS),
])
def test_scn_rf09_32_toolsReturnTheSameSlicesAsTheBackend(route, ids):
    growth = fixture("growth")
    api = FixtureApi(growth)

    result = api.call_tool(api.job(1), route)

    assert [item.id for item in result.indicators] == ids
    assert result.indicator_map() == {key: growth.indicators[key] for key in ids}
    assert api.tool_routes == [route]


def test_scn_rf09_32_indicatorsToolReturnsEverythingInBackendOrder():
    growth = fixture("growth")
    api = FixtureApi(growth)

    result = api.call_tool(api.job(1), "indicators")

    assert [item.id for item in result.indicators] == list(growth.indicators)


def test_scn_rf09_32_slicesSkipIndicatorsTheFixtureDoesNotHave():
    api = FixtureApi(fixture("no-data"))

    result = api.call_tool(api.job(1), "compare-periods")

    assert [item.id for item in result.indicators] == ["current.total", "previous.total", "change.absolute"]


def test_scn_rf09_32_jobCarriesTheFixtureRegionAndWindow():
    growth = fixture("growth")
    api = FixtureApi(growth)

    job = api.job(2)
    result = api.call_tool(job, "indicators")

    assert job.region.name == growth.region
    assert job.window_days == 30
    assert job.window_end - job.window_start == timedelta(days=30)
    assert "growth" in job.id and job.id.endswith("2")
    assert result.region.name == growth.region
    assert result.window.previous_start == job.window_start - timedelta(days=30)
    assert api.job(2).lease_token != job.lease_token


def test_scn_rf09_32_unknownRouteIsAnError():
    api = FixtureApi(fixture("growth"))

    with pytest.raises(ValueError, match="sql"):
        api.call_tool(api.job(1), "sql")


# SCN-RF09-33 ------------------------------------------------------------------------------------------------


def test_scn_rf09_33_belowMinimumOnlyInsufficientIsAccepted():
    api = FixtureApi(fixture("few-reports"))
    job = api.job(1)

    with pytest.raises(ResultRejected) as rejection:
        api.submit_result(job, {"level": "HIGH"})

    assert "INSUFFICIENT" in rejection.value.fields["level"]
    api.submit_result(job, {"level": "INSUFFICIENT"})
    assert api.results == [{"level": "INSUFFICIENT"}]


def test_scn_rf09_33_atOrAboveMinimumAnyLevelIsAccepted():
    api = FixtureApi(fixture("decline"))

    api.submit_result(api.job(1), {"level": "HIGH"})

    assert api.results == [{"level": "HIGH"}]


def test_scn_rf09_33_agentCorrectsTheLevelLikeInProduction():
    api = FixtureApi(fixture("few-reports"))
    evidence = [{"indicator": "Denúncias na janela", "value": 2, "sourceId": "current.total"},
                {"indicator": "Variação", "value": 100.0, "sourceId": "change.percent"}]
    ollama = ScriptedOllama([calls("get_region_summary", "compare_periods"), text(answer("HIGH", evidence)),
                             text(answer("INSUFFICIENT", []))])
    report = AgentReport()

    AnalysisAgent(api, ollama, max_rounds=5).run(api.job(1), time.monotonic() + 60, report)

    correction = ollama.calls[2]["messages"][-1]["content"]
    assert "level" in correction and "INSUFFICIENT" in correction
    assert [result["level"] for result in api.results] == ["INSUFFICIENT"]
    assert report.level == "INSUFFICIENT"


def test_scn_rf09_33_insufficientRightAwayNeedsNoCorrection():
    api = FixtureApi(fixture("no-data"))
    ollama = ScriptedOllama([calls("get_indicators"), text(answer("INSUFFICIENT", []))])

    AnalysisAgent(api, ollama, max_rounds=5).run(api.job(1), time.monotonic() + 60)

    assert len(ollama.calls) == 2
    assert api.results[0]["level"] == "INSUFFICIENT"

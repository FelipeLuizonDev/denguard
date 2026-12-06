"""Laço do agente: o modelo escolhe as ferramentas, o código confere (SCN-RF09-19 a 25, ADR 0007)."""

import json

import pytest

from denguard_agent.agent.loop import AnalysisAgent, AnalysisTimeout, InvalidOutput
from denguard_agent.agent.prompt import PROMPT_VERSION, load_prompt
from denguard_agent.clients.denguard_api import LeaseLost
from denguard_agent.clients.ollama import ModelUnavailable

from .fakes import JUSTIFICATION, FakeApi, ScriptedOllama, calls, claimed_job, final, text


class Clock:
    def __init__(self, start: float = 1000.0) -> None:
        self.now = start

    def __call__(self) -> float:
        return self.now


def agent(api, ollama, rounds=5, clock=None) -> AnalysisAgent:
    return AnalysisAgent(api, ollama, max_rounds=rounds, monotonic=clock or Clock())


def run(api, ollama, rounds=5, deadline=1240.0, clock=None):
    return agent(api, ollama, rounds, clock).run(claimed_job(), deadline=deadline)


def tool_messages(call: dict) -> list[dict]:
    return [item for item in call["messages"] if item["role"] == "tool"]


def last_user_message(call: dict) -> str:
    return [item for item in call["messages"] if item["role"] == "user"][-1]["content"]


def test_scn_rf09_20_modelChoosesToolsThenAnswers():
    api = FakeApi()
    ollama = ScriptedOllama([calls("get_region_summary"), calls("compare_periods"), final()])

    report = run(api, ollama)

    assert api.tool_routes == ["region-summary", "compare-periods"]
    assert report.rounds == 3
    assert report.tools == ["get_region_summary", "compare_periods"]
    assert report.level == "HIGH"
    assert api.results == [{
        "level": "HIGH",
        "justification": JUSTIFICATION,
        "evidence": [
            {"indicator": "Denúncias na janela", "value": 12, "sourceId": "current.total"},
            {"indicator": "Variação", "value": 100.0, "sourceId": "change.percent"},
        ],
        "limitations": ["Classificação experimental baseada só em denúncias."],
        "recommendations": ["Priorizar a vistoria das denúncias abertas."],
        "model": "qwen3:4b",
        "promptVersion": PROMPT_VERSION,
    }]


def test_scn_rf09_20_conversationCarriesPromptJobAndToolData():
    api = FakeApi()
    ollama = ScriptedOllama([calls("get_region_summary", "compare_periods"), final()])

    run(api, ollama)

    first = ollama.calls[0]
    assert first["messages"][0] == {"role": "system", "content": load_prompt(PROMPT_VERSION)}
    assert "Americana Sudoeste" in first["messages"][1]["content"]
    assert "30 dias" in first["messages"][1]["content"]
    assert [item["function"]["name"] for item in first["tools"]] == [
        "get_region_summary", "compare_periods", "get_indicators"]
    assert first["schema"] is None

    second = ollama.calls[1]
    results = tool_messages(second)
    assert [item["tool_name"] for item in results] == ["get_region_summary", "compare_periods"]
    data = json.loads(results[1]["content"])
    assert data["region"] == "Americana Sudoeste"
    assert {"id": "change.percent", "value": 100.0} in data["indicators"]
    assert second["messages"][2]["role"] == "assistant"


def test_scn_rf09_19_refusedToolCallsGoBackToTheModelAndSpendARound():
    api = FakeApi()
    ollama = ScriptedOllama([
        calls("run_sql"),
        calls("get_region_summary", arguments={"region": "Centro"}),
        calls("get_indicators"),
        final(evidence=[{"indicator": "Total", "value": 12, "sourceId": "current.total"}]),
    ])

    report = run(api, ollama)

    assert api.tool_routes == ["indicators"]
    assert report.rounds == 4
    refusals = tool_messages(ollama.calls[2])
    assert "run_sql" in refusals[0]["content"]
    assert "argumento" in refusals[1]["content"]


def test_scn_rf09_21_finalAnswerBeforeAnyToolIsCorrected():
    api = FakeApi()
    ollama = ScriptedOllama([final(), calls("compare_periods"), final()])

    report = run(api, ollama)

    assert report.rounds == 3
    assert "ferramentas" in last_user_message(ollama.calls[1])
    assert len(api.results) == 1


def test_scn_rf09_22_invalidAnswerIsCorrectedWithTheErrors():
    api = FakeApi()
    ollama = ScriptedOllama([
        calls("compare_periods"),
        final(level="EXTREME", confidence=0.9,
              evidence=[{"indicator": "Abertas", "value": 9, "sourceId": "open.now"}]),
        text("isto não é JSON"),
        final(),
    ])

    report = run(api, ollama)

    assert report.rounds == 4
    correction = last_user_message(ollama.calls[2])
    assert "level" in correction
    assert "confidence" in correction
    assert "open.now" in correction
    assert "JSON" in last_user_message(ollama.calls[3])
    assert api.results[0]["level"] == "HIGH"


def test_scn_rf09_24_backendRejectionIsForwardedToTheModel():
    fields = {"level": "com menos denúncias que o mínimo na janela, só INSUFFICIENT é aceito"}
    api = FakeApi(rejections=[fields])
    ollama = ScriptedOllama([
        calls("compare_periods"),
        final(),
        final(level="INSUFFICIENT", evidence=[]),
    ])

    report = run(api, ollama)

    assert report.level == "INSUFFICIENT"
    assert "só INSUFFICIENT é aceito" in last_user_message(ollama.calls[2])
    assert [item["level"] for item in api.results] == ["INSUFFICIENT"]


def test_scn_rf09_24_rejectionWithoutRoundsLeftIsInvalidOutput():
    api = FakeApi(rejections=[{"level": "recusado"}, {"level": "recusado"}])
    ollama = ScriptedOllama([calls("compare_periods"), final(), final()])

    with pytest.raises(InvalidOutput) as error:
        run(api, ollama, rounds=3)

    assert error.value.rounds == 3
    assert api.results == []


def test_scn_rf09_25_lastRoundHasNoToolsAndForcesTheFormat():
    api = FakeApi()
    only_total = [{"indicator": "Denúncias na janela", "value": 12, "sourceId": "current.total"}]
    ollama = ScriptedOllama([calls("get_region_summary")] * 4 + [final(evidence=only_total)])

    report = run(api, ollama)

    assert report.rounds == 5
    assert all(call["tools"] for call in ollama.calls[:4])
    assert ollama.calls[4]["tools"] is None
    schema = ollama.calls[4]["schema"]
    assert set(schema["required"]) >= {"level", "justification", "evidence", "limitations"}
    assert schema["additionalProperties"] is False
    assert len(api.results) == 1


def test_scn_rf09_25_stillInvalidAtTheLastRoundIsInvalidOutput():
    api = FakeApi()
    ollama = ScriptedOllama([calls("get_region_summary")] * 4 + [text("{}")])

    with pytest.raises(InvalidOutput) as error:
        run(api, ollama)

    assert error.value.rounds == 5
    assert api.results == []


def test_scn_rf09_25_noToolEverCalledIsInvalidOutput():
    ollama = ScriptedOllama([final(), final()])

    with pytest.raises(InvalidOutput):
        run(FakeApi(), ollama, rounds=2)


def test_scn_rnf14_4_eachModelCallGetsTheRemainingTime():
    clock = Clock()
    ollama = ScriptedOllama([calls("compare_periods"), final()])

    def advance(*args, **kwargs):
        clock.now += 100
        return original(*args, **kwargs)

    original, ollama.chat = ollama.chat, advance
    run(FakeApi(), ollama, deadline=1240.0, clock=clock)

    assert [call["timeout"] for call in ollama.calls] == [240.0, 140.0]


def test_scn_rnf14_4_noTimeLeftIsATimeout():
    clock = Clock()
    ollama = ScriptedOllama([calls("compare_periods")])

    def advance(*args, **kwargs):
        clock.now += 300
        return original(*args, **kwargs)

    original, ollama.chat = ollama.chat, advance
    with pytest.raises(AnalysisTimeout):
        run(FakeApi(), ollama, deadline=1240.0, clock=clock)


def test_modelAndApiErrorsPropagateToTheWorker():
    with pytest.raises(ModelUnavailable):
        run(FakeApi(), ScriptedOllama([ModelUnavailable("500")]))

    api = FakeApi()
    api.errors["tool"] = LeaseLost("409")
    with pytest.raises(LeaseLost):
        run(api, ScriptedOllama([calls("compare_periods")]))

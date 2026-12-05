"""Leitura e validação local da resposta final do modelo (SCN-RF09-22, 23)."""

import json
from decimal import Decimal

import pytest

from denguard_agent.domain.failure import FailureCode, failure_for
from denguard_agent.domain.output import OutputError, extract_json, parse_result
from denguard_agent.domain.result import AttentionLevel

SEEN = {"current.total": Decimal("12"), "change.percent": Decimal("50.0"), "current.pendingShare": Decimal("0.75")}


def answer(**overrides) -> dict:
    body = {
        "level": "MODERATE",
        "justification": "Doze denúncias na janela, com alta de 50% sobre o período anterior.",
        "evidence": [
            {"indicator": "Denúncias na janela", "value": 12, "sourceId": "current.total"},
            {"indicator": "Variação", "value": 50.0, "sourceId": "change.percent"},
        ],
        "limitations": ["Classificação experimental baseada só em denúncias."],
        "recommendations": ["Priorizar a vistoria das denúncias abertas."],
    }
    body.update(overrides)
    return body


def test_scn_rf09_22_validAnswerIsAccepted():
    result = parse_result(json.dumps(answer()), SEEN)

    assert result.level is AttentionLevel.MODERATE
    assert [item.source_id for item in result.evidence] == ["current.total", "change.percent"]
    assert result.to_request("qwen3:4b", "v1") == {
        **answer(),
        "evidence": [
            {"indicator": "Denúncias na janela", "value": 12, "sourceId": "current.total"},
            {"indicator": "Variação", "value": 50.0, "sourceId": "change.percent"},
        ],
        "model": "qwen3:4b",
        "promptVersion": "v1",
    }


def test_scn_rf09_22_insufficientMayHaveNoEvidence():
    result = parse_result(json.dumps(answer(level="INSUFFICIENT", evidence=[], recommendations=[])), SEEN)

    assert result.level is AttentionLevel.INSUFFICIENT
    assert result.evidence == []


@pytest.mark.parametrize(
    ("overrides", "fragment"),
    [
        ({"level": "EXTREME"}, "level"),
        ({"confidence": 0.93}, "confidence"),
        ({"model": "outro"}, "model"),
        ({"justification": "   "}, "justification"),
        ({"justification": "x" * 2001}, "justification"),
        ({"evidence": []}, "evidence"),
        ({"evidence": [{"indicator": "Inventado", "value": 1, "sourceId": "open.now"}]}, "open.now"),
        ({"evidence": [{"indicator": "Total", "value": 13, "sourceId": "current.total"}]}, "current.total"),
        ({"evidence": [{"indicator": "Total", "value": 12}]}, "sourceId"),
        ({"evidence": [{"indicator": "", "value": 12, "sourceId": "current.total"}]}, "indicator"),
        ({"limitations": []}, "limitations"),
        ({"recommendations": ["a", "b", "c", "d", "e", "f"]}, "recommendations"),
        ({"recommendations": ["x" * 301]}, "recommendations"),
        ({"limitations": ["com\u0007controle"]}, "limitations"),
    ],
)
def test_scn_rf09_22_invalidAnswerListsTheProblem(overrides, fragment):
    with pytest.raises(OutputError) as error:
        parse_result(json.dumps(answer(**overrides)), SEEN)

    assert error.value.errors
    assert any(fragment in item for item in error.value.errors)


def test_scn_rf09_22_allProblemsComeTogether():
    body = answer(level="EXTREME", confidence=0.9,
                  evidence=[{"indicator": "Total", "value": 99, "sourceId": "current.total"}])

    with pytest.raises(OutputError) as error:
        parse_result(json.dumps(body), SEEN)

    joined = " | ".join(error.value.errors)
    assert "level" in joined
    assert "confidence" in joined
    assert "current.total" in joined


@pytest.mark.parametrize("text", ["", "não é JSON", "[1, 2]", "{\"level\": "])
def test_scn_rf09_22_brokenJsonIsAnOutputError(text):
    with pytest.raises(OutputError) as error:
        parse_result(text, SEEN)

    assert "JSON" in error.value.errors[0]


def test_scn_rf09_23_thinkingBlockAndCodeFencesAreRemoved():
    raw = "<think>\nVou pensar sobre {isto}.\n</think>\n```json\n" + json.dumps(answer()) + "\n```\n"

    assert json.loads(extract_json(raw)) == answer()
    assert parse_result(raw, SEEN).level is AttentionLevel.MODERATE


def test_scn_rf09_23_textAroundTheObjectIsIgnored():
    raw = "Aqui está o resultado:\n" + json.dumps(answer()) + "\nObrigado."

    assert json.loads(extract_json(raw)) == answer()


@pytest.mark.parametrize(
    ("code", "retryable", "message"),
    [
        (FailureCode.MODEL_UNAVAILABLE, True, "O modelo de IA não está disponível."),
        (FailureCode.TIMEOUT, True, "A análise não terminou dentro do prazo."),
        (FailureCode.INVALID_OUTPUT, True, "O modelo não produziu um resultado válido."),
        (FailureCode.WORKER_ERROR, False, "Erro interno do worker de IA."),
    ],
)
def test_failureCodesCarryFixedMessageAndRetryFlag(code, retryable, message):
    failure = failure_for(code)

    assert failure.to_request() == {"code": code.value, "message": message, "retryable": retryable}

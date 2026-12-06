"""Prompt versionado (SCN-RF09-26, 37) e ferramentas fechadas no código (SCN-RF09-19)."""

import pytest

from denguard_agent.agent.prompt import PROMPT_VERSION, load_prompt, prompt_hash
from denguard_agent.agent.tools import TOOLS, ToolCallError, resolve_tool, tool_definitions

# Hashes dos textos publicados. Mudar o prompt exige um arquivo novo (v3), nunca editar um existente.
V1_SHA256 = "44f6c852ae25f219fab6612a76e834d6595ae4a476c46fd443067330655df00e"
V2_SHA256 = "76e852d2f25bc2ff69ec0ac85cdad2e60bfaa5746fd4cbd3f19adc632b9e00b9"
V3_SHA256 = "d12a57376254420e71d7b59b40e30bf86c5d05fbe0f978a02a2e4d3405ec9197"


def test_scn_rf09_37_workerUsesV3ByDefault():
    # v3: mesma rubrica do v2, em passos, com a justificativa antes do nível (iteração da T1.12, P5).
    assert PROMPT_VERSION == "v3"


def test_scn_rf09_26_v1IsImmutable():
    assert prompt_hash("v1") == V1_SHA256


def test_scn_rf09_26_v1CarriesTheRules():
    text = load_prompt("v1")

    for fragment in [
        "não é uma previsão epidemiológica",
        "get_region_summary",
        "compare_periods",
        "get_indicators",
        "sourceId",
        "INSUFFICIENT",
        "menos de 3 denúncias",
        "ausência de denúncia não prova ausência de risco",
        "porcentagem de confiança",
        "LOW",
        "MODERATE",
        "HIGH",
    ]:
        assert fragment in text, fragment


def test_scn_rf09_37_v2IsImmutable():
    assert prompt_hash("v2") == V2_SHA256


def test_scn_rf09_37_v2CarriesTheV1RulesAndTheRubric():
    text = load_prompt("v2")

    for fragment in [
        "não é uma previsão epidemiológica",
        "get_region_summary",
        "compare_periods",
        "get_indicators",
        "sourceId",
        "ausência de risco",
        "porcentagem de confiança",
        # Rubrica (T1.12, P1), com os limiares e a ordem das regras.
        "R1. INSUFFICIENT: current.total menor que 3",
        "current.total maior ou igual a 15",
        "change.percent maior ou igual a 100 e current.total maior ou igual a 6",
        "open.now maior ou igual a 10 e open.oldestDays maior ou igual a 14",
        "current.total maior ou igual a 6",
        "change.absolute maior ou igual a 3",
        "open.oldestDays maior ou igual a 7",
        "R4. LOW",
        "current.dismissedShare for maior ou igual a 0,5 e current.dismissed for maior ou igual a 3",
        "Um indicador que as ferramentas não devolveram não satisfaz a regra",
        "diga qual regra da rubrica",
    ]:
        assert fragment in text, fragment


def test_scn_rf09_37_v3IsImmutable():
    assert prompt_hash("v3") == V3_SHA256


def test_scn_rf09_37_v3CarriesTheSameRubricAsSteps():
    text = load_prompt("v3")

    for fragment in [
        "não é uma previsão epidemiológica",
        "get_region_summary",
        "compare_periods",
        "get_indicators",
        "sourceId",
        "ausência de risco",
        "porcentagem de confiança",
        "Passo 1. Se current.total for 0, 1 ou 2 (menor que 3), o nível é INSUFFICIENT",
        "(a) current.total maior ou igual a 15",
        "(b) change.percent maior ou igual a 100 E current.total maior ou igual a 6",
        "(c) open.now maior ou igual a 10 E open.oldestDays maior ou igual a 14",
        "(a) current.total maior ou igual a 6",
        "(b) change.absolute maior ou igual a 3",
        "(c) open.oldestDays maior ou igual a 7",
        "Passo 4. Se nenhum passo anterior definiu o nível, ele é LOW",
        "current.dismissedShare for maior ou igual a 0,5 E current.dismissed for maior ou igual a 3",
        "Um indicador que as ferramentas não devolveram conta como condição falsa",
        "Escreva primeiro a justificativa",
    ]:
        assert fragment in text, fragment


def test_scn_rf09_26_unknownVersionIsAnError():
    with pytest.raises(FileNotFoundError):
        load_prompt("v99")


def test_scn_rf09_19_modelSeesExactlyThreeToolsWithoutParameters():
    definitions = tool_definitions()

    assert [item["function"]["name"] for item in definitions] == [
        "get_region_summary", "compare_periods", "get_indicators"]
    for item in definitions:
        assert item["type"] == "function"
        assert item["function"]["description"]
        assert item["function"]["parameters"] == {"type": "object", "properties": {}}


def test_scn_rf09_19_eachToolMapsToAFixedRoute():
    assert {name: tool.route for name, tool in TOOLS.items()} == {
        "get_region_summary": "region-summary",
        "compare_periods": "compare-periods",
        "get_indicators": "indicators",
    }
    assert resolve_tool("compare_periods", {}) is TOOLS["compare_periods"]
    assert resolve_tool("get_indicators", None) is TOOLS["get_indicators"]


@pytest.mark.parametrize(
    ("name", "arguments", "fragment"),
    [
        ("run_sql", {}, "run_sql"),
        ("http_get", {"url": "http://exemplo"}, "http_get"),
        ("get_region_summary", {"region": "Centro"}, "argumento"),
        ("compare_periods", {"start": "2026-01-01"}, "argumento"),
        ("get_indicators", "SELECT 1", "argumento"),
    ],
)
def test_scn_rf09_19_unknownToolOrArgumentsAreRefused(name, arguments, fragment):
    with pytest.raises(ToolCallError) as error:
        resolve_tool(name, arguments)

    assert fragment in str(error.value)

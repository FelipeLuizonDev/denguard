"""Prompt versionado (SCN-RF09-26, 37) e ferramentas fechadas no código (SCN-RF09-19)."""

from decimal import Decimal

import pytest

from denguard_agent.agent.prompt import PROMPT_VERSION, load_prompt, prompt_hash
from denguard_agent.agent.tools import TOOLS, ToolCallError, resolve_tool, tool_definitions
from denguard_agent.evaluation.fixtures import load_fixtures

# Hashes dos textos publicados. Mudar o prompt exige um arquivo novo (v6), nunca editar um existente.
V1_SHA256 = "44f6c852ae25f219fab6612a76e834d6595ae4a476c46fd443067330655df00e"
V2_SHA256 = "76e852d2f25bc2ff69ec0ac85cdad2e60bfaa5746fd4cbd3f19adc632b9e00b9"
V3_SHA256 = "d12a57376254420e71d7b59b40e30bf86c5d05fbe0f978a02a2e4d3405ec9197"
V4_SHA256 = "7aa3f895a8034a51d7e5c56a6f50990592820f3970d9fc0793600a856699c995"
V5_SHA256 = "8a2589a5578d28f053d8938aceec4bb5a2395ebe2c43231b5da634fe9dd07c81"


def test_scn_rf09_51_workerUsesV5ByDefault():
    # v5: rubrica do v3 com o indicador ausente explícito e exemplos dos dois ramos do passo 5 (T1.12a).
    assert PROMPT_VERSION == "v5"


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


def test_scn_rf09_51_v4IsImmutable():
    assert prompt_hash("v4") == V4_SHA256


def test_scn_rf09_51_v4KeepsTheV3RubricAndMakesMissingIndicatorsExplicit():
    text = load_prompt("v4")

    for fragment in [
        "não é uma previsão epidemiológica",
        "get_region_summary",
        "compare_periods",
        "get_indicators",
        "sourceId",
        "ausência de risco",
        "porcentagem de confiança",
        # Mesma rubrica do v3 (T1.12a, regra 1).
        "Passo 1. Se current.total for 0, 1 ou 2 (menor que 3), o nível é INSUFFICIENT",
        "(a) current.total maior ou igual a 15",
        "(b) change.percent maior ou igual a 100 E current.total maior ou igual a 6",
        "(c) open.now maior ou igual a 10 E open.oldestDays maior ou igual a 14",
        "(a) current.total maior ou igual a 6",
        "(b) change.absolute maior ou igual a 3",
        "(c) open.oldestDays maior ou igual a 7",
        "Passo 4. Se nenhum passo anterior definiu o nível, ele é LOW",
        "current.dismissedShare for maior ou igual a 0,5 E current.dismissed for maior ou igual a 3",
        "Escreva primeiro a justificativa",
        # O que o v4 acrescenta.
        "toda condição que o usa é falsa. A falta de um dado nunca define o nível nem o faz subir",
        "o passo 2 não define o nível: escreva isso e siga para o passo 3",
        "o passo 3 não define o nível: siga para o passo 4",
        "não é preciso procurá-lo em outra ferramenta",
        "(b) change.percent não foi devolvido: falsa",
        "Nível MODERATE",
    ]:
        assert fragment in text, fragment


def test_scn_rf09_51_v4ExampleWithAMissingIndicatorDoesNotCopyAnyFixture():
    # Exemplo do v4: current.total = 9, open.now = 10, open.oldestDays = 5 (regra 6 da T1.12a).
    example = {"current.total": 9, "open.now": 10, "open.oldestDays": 5}
    assert "current.total = 9" in load_prompt("v4")
    for fixture in load_fixtures():
        for name, value in example.items():
            assert fixture.indicators.get(name) != value, (fixture.id, name)


def test_scn_rf09_51_v5IsImmutable():
    assert prompt_hash("v5") == V5_SHA256


def test_scn_rf09_51_v5DiffersFromV4OnlyInTheAdjustmentOfTheMissingIndicatorExample():
    # No v4, todos os exemplos terminavam "sem ajuste", e o modelo deixou de aplicar o passo 5 (mostly-dismissed).
    v4, v5 = load_prompt("v4"), load_prompt("v5")
    v4_end = "Nível MODERATE. Passo 5: current.dismissed = 0, sem ajuste.\" O nível"
    v5_end = ("Nível MODERATE. Passo 5: current.dismissedShare = 0.67 é maior ou igual a 0,5 e current.dismissed = 4 "
              "é maior ou igual a 3: desce um degrau. Nível LOW.\" O nível")

    assert v4_end in v4
    assert v5 == v4.replace(v4_end, v5_end)


def test_scn_rf09_51_v5ExampleWithAMissingIndicatorDoesNotCopyAnyFixture():
    example = {"current.total": 9, "open.now": 10, "open.oldestDays": 5, "current.dismissed": 4,
               "current.dismissedShare": Decimal("0.67")}
    assert "current.dismissed = 4" in load_prompt("v5")
    for fixture in load_fixtures():
        for name, value in example.items():
            assert fixture.indicators.get(name) != value, (fixture.id, name)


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

"""Prompt versionado (SCN-RF09-26) e ferramentas fechadas no código (SCN-RF09-19)."""

import pytest

from denguard_agent.agent.prompt import PROMPT_VERSION, load_prompt, prompt_hash
from denguard_agent.agent.tools import TOOLS, ToolCallError, resolve_tool, tool_definitions

# Hash do texto do v1. Mudar o prompt exige um arquivo novo (v2), nunca editar o v1.
V1_SHA256 = "079ed3e378b31ebd102736cb15a727ed78f260f8b955481937b3941b46d61fbc"


def test_scn_rf09_26_currentVersionIsV1():
    assert PROMPT_VERSION == "v1"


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

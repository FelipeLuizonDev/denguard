"""Ferramentas que o modelo pode chamar. A lista e as rotas são fixas no código; o modelo só escolhe o nome."""

from __future__ import annotations

from dataclasses import dataclass


@dataclass(frozen=True)
class Tool:
    name: str
    route: str
    description: str


TOOLS: dict[str, Tool] = {
    tool.name: tool
    for tool in [
        Tool("get_region_summary", "region-summary",
             "Resumo da região na janela da análise: total de denúncias, contagem por status e denúncias "
             "ainda abertas (open.now, open.oldestDays)."),
        Tool("compare_periods", "compare-periods",
             "Compara a janela da análise com a janela anterior de mesmo tamanho: current.total, "
             "previous.total, change.absolute e change.percent."),
        Tool("get_indicators", "indicators", "Todos os indicadores disponíveis da região na janela da análise."),
    ]
}


class ToolCallError(ValueError):
    """Chamada recusada; a mensagem vai ao modelo, e nenhuma rota é chamada."""


def tool_definitions() -> list[dict]:
    """Definições no formato de ferramentas do Ollama. Nenhuma tem parâmetros."""
    return [
        {
            "type": "function",
            "function": {
                "name": tool.name,
                "description": tool.description,
                "parameters": {"type": "object", "properties": {}},
            },
        }
        for tool in TOOLS.values()
    ]


def resolve_tool(name: str, arguments: object) -> Tool:
    """Confere nome e argumentos. Só nomes da lista, sem argumento algum."""
    tool = TOOLS.get(name)
    if tool is None:
        raise ToolCallError(f"A ferramenta '{name}' não existe. Use get_region_summary, compare_periods ou "
                            "get_indicators.")
    if arguments not in (None, {}):
        raise ToolCallError(f"A ferramenta '{name}' não aceita argumento: a região e a janela já são as da "
                            "análise. Chame sem argumentos.")
    return tool

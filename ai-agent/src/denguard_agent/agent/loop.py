"""Laço do agente (ADR 0007): o modelo escolhe as ferramentas; o código confere chamadas, saída e prazo."""

from __future__ import annotations

import json
import time
from collections.abc import Callable
from dataclasses import dataclass, field
from decimal import Decimal

from denguard_agent.agent.prompt import PROMPT_VERSION, load_prompt
from denguard_agent.agent.tools import ToolCallError, resolve_tool, tool_definitions
from denguard_agent.clients.denguard_api import DenguardApiClient, ResultRejected
from denguard_agent.clients.ollama import ChatMessage, OllamaClient
from denguard_agent.domain.contract import ClaimedJob, ToolResult
from denguard_agent.domain.output import OutputError, parse_result
from denguard_agent.domain.result import AnalysisResult

NEED_TOOLS = ("Consulte as ferramentas antes de concluir: a evidência precisa vir dos números que elas "
              "devolvem. Chame ao menos uma delas.")


class AnalysisTimeout(Exception):
    """O prazo do job acabou antes da resposta final."""


class InvalidOutput(Exception):
    """As rodadas acabaram sem um resultado aceito."""

    def __init__(self, rounds: int) -> None:
        super().__init__(f"sem resultado válido em {rounds} rodadas")
        self.rounds = rounds


@dataclass
class AgentReport:
    """Resumo do que aconteceu, para log; sem texto do modelo."""

    rounds: int = 0
    tools: list[str] = field(default_factory=list)
    level: str | None = None
    corrections: int = 0


def result_schema() -> dict:
    """Esquema JSON da resposta final, usado como `format` na última rodada."""
    return AnalysisResult.model_json_schema(by_alias=True)


class AnalysisAgent:
    def __init__(self, api: DenguardApiClient, ollama: OllamaClient, max_rounds: int,
                 prompt_version: str = PROMPT_VERSION, monotonic: Callable[[], float] = time.monotonic) -> None:
        self._api = api
        self._ollama = ollama
        self._max_rounds = max_rounds
        self._prompt_version = prompt_version
        self._prompt = load_prompt(prompt_version)
        self._monotonic = monotonic

    def run(self, job: ClaimedJob, deadline: float, report: AgentReport | None = None) -> AgentReport:
        """Conduz as rodadas até o backend aceitar o resultado.

        Levanta `InvalidOutput`, `AnalysisTimeout` ou as exceções dos clientes, que o worker traduz em falha.
        """
        report = report if report is not None else AgentReport()
        messages: list[dict] = [{"role": "system", "content": self._prompt},
                                {"role": "user", "content": _task(job)}]
        seen: dict[str, Decimal] = {}

        for round_number in range(1, self._max_rounds + 1):
            last = round_number == self._max_rounds
            remaining = deadline - self._monotonic()
            if remaining <= 0:
                raise AnalysisTimeout()
            message = self._ollama.chat(messages, tools=None if last else tool_definitions(),
                                        schema=result_schema() if last else None, timeout=remaining)
            report.rounds = round_number
            messages.append(_assistant(message))

            if message.tool_calls and not last:
                for call in message.tool_calls:
                    messages.append(self._run_tool(job, call.name, call.arguments, seen, report))
                continue
            if not seen:
                if last:
                    break
                messages.append({"role": "user", "content": NEED_TOOLS})
                report.corrections += 1
                continue
            try:
                result = parse_result(message.content, seen)
                self._api.submit_result(job, result.to_request(self._ollama.model, self._prompt_version))
            except OutputError as error:
                messages.append({"role": "user", "content": _correction(error.errors)})
                report.corrections += 1
                continue
            except ResultRejected as rejection:
                problems = [f"{name}: {text}" for name, text in rejection.fields.items()]
                messages.append({"role": "user", "content": _correction(problems or ["resultado recusado"])})
                report.corrections += 1
                continue
            report.level = result.level.value
            return report
        raise InvalidOutput(report.rounds)

    def _run_tool(self, job: ClaimedJob, name: str, arguments: object, seen: dict[str, Decimal],
                  report: AgentReport) -> dict:
        try:
            tool = resolve_tool(name, arguments)
        except ToolCallError as error:
            return {"role": "tool", "tool_name": name, "content": str(error)}
        result = self._api.call_tool(job, tool.route)
        seen.update(result.indicator_map())
        report.tools.append(tool.name)
        return {"role": "tool", "tool_name": tool.name, "content": _tool_content(result)}


def _task(job: ClaimedJob) -> str:
    return (f"Analise a região {job.region.name} na janela de {job.window_days} dias, de "
            f"{job.window_start:%d/%m/%Y %H:%M} a {job.window_end:%d/%m/%Y %H:%M} (UTC). Consulte as ferramentas "
            "e responda só com o objeto JSON do formato pedido.")


def _assistant(message: ChatMessage) -> dict:
    entry = {"role": "assistant", "content": message.content}
    if message.raw.get("tool_calls"):
        entry["tool_calls"] = message.raw["tool_calls"]
    return entry


def _tool_content(result: ToolResult) -> str:
    data = {
        "region": result.region.name,
        "window": {"days": result.window.days, "start": result.window.start.isoformat(),
                   "end": result.window.end.isoformat(), "previousStart": result.window.previous_start.isoformat()},
        "indicators": [{"id": item.id, "value": _number(item.value)} for item in result.indicators],
    }
    return json.dumps(data, ensure_ascii=False)


def _number(value: Decimal) -> int | float:
    return int(value) if value == value.to_integral_value() and value.as_tuple().exponent >= 0 else float(value)


def _correction(problems: list[str]) -> str:
    return ("A resposta final tem problemas. Corrija e responda de novo só com o objeto JSON:\n- "
            + "\n- ".join(problems))

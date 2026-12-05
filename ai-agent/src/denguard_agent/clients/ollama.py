"""Cliente do Ollama (`POST /api/chat`, sem streaming). Só HTTP: sem regra de negócio."""

from __future__ import annotations

from dataclasses import dataclass, field

import httpx


class ModelUnavailable(Exception):
    """Ollama fora do ar, com erro ou sem o modelo instalado."""


class ModelTimeout(Exception):
    """O modelo não respondeu dentro do tempo que restava ao job."""


@dataclass(frozen=True)
class ToolCall:
    name: str
    arguments: object


@dataclass(frozen=True)
class ChatMessage:
    content: str
    tool_calls: list[ToolCall] = field(default_factory=list)
    raw: dict = field(default_factory=dict, repr=False)


class OllamaClient:
    def __init__(self, http: httpx.Client, model: str, temperature: float, think: bool) -> None:
        self._http = http
        self.model = model
        self._temperature = temperature
        self._think = think

    def chat(self, messages: list[dict], tools: list[dict] | None = None, schema: dict | None = None,
             timeout: float = 60.0) -> ChatMessage:
        payload: dict = {
            "model": self.model,
            "messages": messages,
            "stream": False,
            "think": self._think,
            "options": {"temperature": self._temperature},
        }
        if tools:
            payload["tools"] = tools
        if schema is not None:
            payload["format"] = schema
        try:
            response = self._http.post("/api/chat", json=payload, timeout=timeout)
        except httpx.TimeoutException:
            raise ModelTimeout() from None
        except httpx.HTTPError as error:
            raise ModelUnavailable(type(error).__name__) from None
        if response.status_code != httpx.codes.OK:
            raise ModelUnavailable(str(response.status_code))
        try:
            message = response.json()["message"]
        except (ValueError, KeyError, TypeError):
            raise ModelUnavailable("resposta sem mensagem") from None
        calls = [
            ToolCall(str(call.get("function", {}).get("name", "")), call.get("function", {}).get("arguments"))
            for call in message.get("tool_calls") or []
        ]
        return ChatMessage(content=message.get("content") or "", tool_calls=calls, raw=message)

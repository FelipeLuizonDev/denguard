"""Configuração do worker, lida das variáveis de ambiente e validada na subida (T1.11)."""

from __future__ import annotations

from collections.abc import Mapping
from dataclasses import dataclass
from urllib.parse import urlsplit

from pydantic import SecretStr

LOCAL_HOSTS = frozenset({"localhost", "127.0.0.1"})
MIN_WORKER_KEY = 32
MIN_ROUNDS = 2
MAX_ROUNDS = 10
MAX_MODEL = 100
LOG_FORMATS = frozenset({"text", "json"})


class ConfigError(ValueError):
    """Configuração inválida; a mensagem lista todas as variáveis com problema."""


@dataclass(frozen=True)
class Settings:
    """Valores já validados. A chave do worker fica em `SecretStr` e nunca aparece em repr."""

    api_url: str
    worker_key: SecretStr
    ollama_url: str
    ollama_model: str
    max_rounds: int
    time_budget: float
    temperature: float
    think: bool
    poll_interval: float
    log_format: str

    @classmethod
    def from_env(cls, env: Mapping[str, str]) -> Settings:
        """Lê e valida tudo de uma vez; com erro, levanta `ConfigError` com todas as falhas juntas."""
        errors: list[str] = []
        reader = EnvReader(env, errors)

        api_url = reader.url("DENGUARD_API_URL", "http://localhost:8080")
        key = env.get("WORKER_KEY", "").strip()
        if len(key) < MIN_WORKER_KEY:
            errors.append(f"WORKER_KEY: obrigatória, com no mínimo {MIN_WORKER_KEY} caracteres")
        ollama_url = reader.url("OLLAMA_URL", "http://localhost:11434")
        model = env.get("OLLAMA_MODEL", "qwen3:4b-instruct").strip()
        if not 1 <= len(model) <= MAX_MODEL:
            errors.append(f"OLLAMA_MODEL: deve ter entre 1 e {MAX_MODEL} caracteres")
        max_rounds = reader.integer("ANALYSIS_MAX_ROUNDS", 5, MIN_ROUNDS, MAX_ROUNDS)
        time_budget = reader.positive("ANALYSIS_TIME_BUDGET", 240)
        temperature = reader.number("ANALYSIS_TEMPERATURE", 0.2, 0.0, 1.0)
        think = reader.boolean("OLLAMA_THINK", False)
        poll_interval = reader.positive("POLL_INTERVAL", 5)
        log_format = env.get("LOG_FORMAT", "").strip().lower() or "text"
        if log_format not in LOG_FORMATS:
            errors.append("LOG_FORMAT: deve ser vazio (texto) ou json")

        if errors:
            raise ConfigError("Configuração inválida do worker:\n- " + "\n- ".join(errors))
        return cls(api_url, SecretStr(key), ollama_url, model, max_rounds, time_budget, temperature, think,
                   poll_interval, log_format)


class EnvReader:
    """Lê variáveis com padrão, acumulando erros em vez de parar no primeiro."""

    def __init__(self, env: Mapping[str, str], errors: list[str]) -> None:
        self._env = env
        self._errors = errors

    def _raw(self, name: str) -> str | None:
        value = self._env.get(name, "").strip()
        return value or None

    def url(self, name: str, default: str) -> str:
        value = (self._raw(name) or default).rstrip("/")
        parts = urlsplit(value)
        if parts.scheme == "https" and parts.hostname:
            return value
        if parts.scheme == "http" and parts.hostname in LOCAL_HOSTS:
            return value
        self._errors.append(f"{name}: use https (http só para localhost ou 127.0.0.1)")
        return value

    def number(self, name: str, default: float, minimum: float, maximum: float) -> float:
        raw = self._raw(name)
        if raw is None:
            return default
        try:
            value = float(raw)
        except ValueError:
            value = None
        if value is None or not minimum <= value <= maximum:
            self._errors.append(f"{name}: deve ser um número entre {minimum:g} e {maximum:g}")
            return default
        return value

    def positive(self, name: str, default: float) -> float:
        raw = self._raw(name)
        if raw is None:
            return default
        try:
            value = float(raw)
        except ValueError:
            value = None
        if value is None or value <= 0:
            self._errors.append(f"{name}: deve ser um número positivo de segundos")
            return default
        return value

    def integer(self, name: str, default: int, minimum: int, maximum: int) -> int:
        raw = self._raw(name)
        if raw is None:
            return default
        if not raw.isdigit() or not minimum <= int(raw) <= maximum:
            self._errors.append(f"{name}: deve ser um inteiro entre {minimum} e {maximum}")
            return default
        return int(raw)

    def boolean(self, name: str, default: bool) -> bool:
        raw = self._raw(name)
        if raw is None:
            return default
        if raw.lower() in {"true", "1", "sim"}:
            return True
        if raw.lower() in {"false", "0", "nao", "não"}:
            return False
        self._errors.append(f"{name}: deve ser true ou false")
        return default

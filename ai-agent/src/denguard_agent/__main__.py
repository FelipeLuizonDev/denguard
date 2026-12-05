"""Entrada do worker: `python -m denguard_agent`. Códigos de saída: 0 parado, 2 configuração, 3 chave recusada."""

from __future__ import annotations

import logging
import os
import signal
import sys
import threading

import httpx

from denguard_agent.agent.loop import AnalysisAgent
from denguard_agent.clients.denguard_api import ApiUnauthorized, DenguardApiClient
from denguard_agent.clients.ollama import OllamaClient
from denguard_agent.config import ConfigError, Settings
from denguard_agent.logging_setup import setup_logging
from denguard_agent.worker.runner import Worker

API_TIMEOUT = 10.0


def main(argv: list[str] | None = None) -> int:
    try:
        settings = Settings.from_env(os.environ)
    except ConfigError as error:
        print(error, file=sys.stderr)
        return 2
    setup_logging(settings.log_format)
    log = logging.getLogger("denguard_agent")

    stop = threading.Event()
    signal.signal(signal.SIGINT, lambda *_: stop.set())
    if hasattr(signal, "SIGTERM"):
        signal.signal(signal.SIGTERM, lambda *_: stop.set())

    with httpx.Client(base_url=settings.api_url, timeout=API_TIMEOUT) as api_http, \
            httpx.Client(base_url=settings.ollama_url) as ollama_http:
        api = DenguardApiClient(api_http, settings.worker_key.get_secret_value())
        ollama = OllamaClient(ollama_http, settings.ollama_model, settings.temperature, settings.think)
        agent = AnalysisAgent(api, ollama, settings.max_rounds)
        worker = Worker(api, agent, settings.time_budget, settings.poll_interval)
        log.info("Worker de IA iniciado: modelo=%s rodadas=%s orçamento=%.0fs", settings.ollama_model,
                 settings.max_rounds, settings.time_budget)
        try:
            worker.run_forever(stop)
        except ApiUnauthorized:
            log.error("A API recusou a chave do worker (WORKER_KEY); encerrando")
            return 3
    log.info("Worker de IA encerrado")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

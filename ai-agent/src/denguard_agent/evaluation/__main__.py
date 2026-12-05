"""Avaliação da IA: `python -m denguard_agent.evaluation`.

Roda o laço real do agente, com o Ollama real, sobre as fixtures sintéticas e grava `results.json` e
`summary.md`. Não usa a API nem o banco. Códigos de saída: 0 critérios atingidos, 1 não atingidos,
2 argumentos ou configuração inválidos, 3 lote interrompido por modelo indisponível.
"""

from __future__ import annotations

import argparse
import logging
import os
import sys
import time
from collections.abc import Mapping
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path

import httpx

from denguard_agent.agent.prompt import PROMPT_VERSION, load_prompt
from denguard_agent.clients.ollama import OllamaClient
from denguard_agent.config import LOG_FORMATS, MAX_MODEL, MAX_ROUNDS, MIN_ROUNDS, ConfigError, EnvReader
from denguard_agent.evaluation.fixtures import FixtureError, load_fixtures
from denguard_agent.evaluation.report import summarize, write_report
from denguard_agent.evaluation.runner import RunRecord, evaluate
from denguard_agent.logging_setup import setup_logging

MAX_REPEAT = 10

log = logging.getLogger("denguard_agent.evaluation")


@dataclass(frozen=True)
class EvaluationSettings:
    """As variáveis do Ollama e do laço, as mesmas do worker. Dispensa a chave e a URL da API."""

    ollama_url: str
    ollama_model: str
    max_rounds: int
    time_budget: float
    temperature: float
    think: bool
    log_format: str

    @classmethod
    def from_env(cls, env: Mapping[str, str]) -> EvaluationSettings:
        errors: list[str] = []
        reader = EnvReader(env, errors)
        ollama_url = reader.url("OLLAMA_URL", "http://localhost:11434")
        model = env.get("OLLAMA_MODEL", "qwen3:4b-instruct").strip()
        if not 1 <= len(model) <= MAX_MODEL:
            errors.append(f"OLLAMA_MODEL: deve ter entre 1 e {MAX_MODEL} caracteres")
        max_rounds = reader.integer("ANALYSIS_MAX_ROUNDS", 5, MIN_ROUNDS, MAX_ROUNDS)
        time_budget = reader.positive("ANALYSIS_TIME_BUDGET", 240)
        temperature = reader.number("ANALYSIS_TEMPERATURE", 0.2, 0.0, 1.0)
        think = reader.boolean("OLLAMA_THINK", False)
        log_format = env.get("LOG_FORMAT", "").strip().lower() or "text"
        if log_format not in LOG_FORMATS:
            errors.append("LOG_FORMAT: deve ser vazio (texto) ou json")
        if errors:
            raise ConfigError("Configuração inválida da avaliação:\n- " + "\n- ".join(errors))
        return cls(ollama_url, model, max_rounds, time_budget, temperature, think, log_format)


def main(argv: list[str] | None = None, env: Mapping[str, str] | None = None, ollama=None) -> int:
    """`ollama` só é passado nos testes; sem ele, conecta ao Ollama de `OLLAMA_URL`."""
    try:
        args = _parser().parse_args(argv)
    except SystemExit as exit_:
        return int(exit_.code or 0)
    try:
        settings = EvaluationSettings.from_env(os.environ if env is None else env)
        load_prompt(args.prompt)
        fixtures = load_fixtures(args.fixtures)
    except (ConfigError, FixtureError, FileNotFoundError) as error:
        print(error, file=sys.stderr)
        return 2

    setup_logging(settings.log_format)
    if ollama is not None:
        return _run(args, settings, fixtures, ollama)
    with httpx.Client(base_url=settings.ollama_url) as http:
        return _run(args, settings, fixtures,
                    OllamaClient(http, settings.ollama_model, settings.temperature, settings.think))


def _run(args: argparse.Namespace, settings: EvaluationSettings, fixtures, ollama) -> int:
    total = len(fixtures) * args.repeat
    log.info("Avaliação iniciada: modelo=%s prompt=%s fixtures=%s repetições=%s execuções=%s", ollama.model,
             args.prompt, len(fixtures), args.repeat, total)
    started_at = datetime.now().astimezone()
    started = time.monotonic()
    done: list[RunRecord] = []

    def progress(record: RunRecord) -> None:
        done.append(record)
        log.info("Execução %s/%s: fixture=%s rodada=%s desfecho=%s nível=%s esperado=%s rodadas=%s tempo=%.0fs",
                 len(done), total, record.fixture, record.run, record.outcome.value, record.level,
                 record.expected_level, record.rounds, record.seconds)

    evaluation = evaluate(fixtures, args.repeat, ollama, prompt_version=args.prompt,
                          max_rounds=settings.max_rounds, time_budget=settings.time_budget, on_record=progress)
    meta = {"model": ollama.model, "promptVersion": args.prompt, "repeat": args.repeat,
            "fixtures": ", ".join(fixture.id for fixture in fixtures), "temperature": settings.temperature,
            "think": settings.think, "maxRounds": settings.max_rounds, "timeBudget": settings.time_budget,
            "startedAt": started_at.isoformat(timespec="seconds"),
            "totalSeconds": round(time.monotonic() - started)}
    results, summary_path = write_report(args.output, evaluation, meta)
    summary = summarize(evaluation)
    log.info("Avaliação %s: %s; relatório em %s e %s", "aprovada" if summary.passed else "reprovada",
             "lote interrompido" if evaluation.aborted else f"{summary.completed}/{summary.total} válidas",
             summary_path, results)
    if evaluation.aborted:
        return 3
    return 0 if summary.passed else 1


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="python -m denguard_agent.evaluation",
                                     description="Avalia o agente de IA sobre as fixtures sintéticas (T1.12).")
    parser.add_argument("--repeat", type=_repeat, default=3, help=f"execuções por fixture, de 1 a {MAX_REPEAT}")
    parser.add_argument("--prompt", default=PROMPT_VERSION, help="versão do prompt, por exemplo v1 ou v2")
    parser.add_argument("--fixtures", type=lambda value: [item.strip() for item in value.split(",") if item.strip()],
                        default=None, help="ids separados por vírgula; padrão: todas")
    parser.add_argument("--output", type=Path,
                        default=Path("evaluation-results") / datetime.now().strftime("%Y%m%d-%H%M%S"),
                        help="pasta do relatório; padrão: evaluation-results/<data-hora>")
    return parser


def _repeat(value: str) -> int:
    if not value.isdigit() or not 1 <= int(value) <= MAX_REPEAT:
        raise argparse.ArgumentTypeError(f"deve ser um inteiro de 1 a {MAX_REPEAT}")
    return int(value)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

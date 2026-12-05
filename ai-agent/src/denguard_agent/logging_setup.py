"""Logs do worker: texto por padrão ou JSON (um evento por linha). Nunca recebem chave, token nem texto do modelo."""

from __future__ import annotations

import json
import logging
import sys
from datetime import UTC, datetime


class JsonFormatter(logging.Formatter):
    def format(self, record: logging.LogRecord) -> str:
        return json.dumps({
            "timestamp": datetime.fromtimestamp(record.created, UTC).isoformat(),
            "level": record.levelname,
            "logger": record.name,
            "message": record.getMessage(),
        }, ensure_ascii=False)


def setup_logging(log_format: str) -> None:
    stream = sys.stderr
    # No Windows o stderr redirecionado sai em cp1252 e quebra os acentos; o log é sempre UTF-8.
    if hasattr(stream, "reconfigure"):
        stream.reconfigure(encoding="utf-8")
    handler = logging.StreamHandler(stream)
    if log_format == "json":
        handler.setFormatter(JsonFormatter())
    else:
        handler.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(name)s - %(message)s"))
    root = logging.getLogger()
    root.handlers[:] = [handler]
    root.setLevel(logging.INFO)
    # As URLs das requisições não trazem segredo, mas poluem o log a cada chamada.
    logging.getLogger("httpx").setLevel(logging.WARNING)

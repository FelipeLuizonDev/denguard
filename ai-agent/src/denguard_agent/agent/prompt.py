"""Prompt do agente, versionado em arquivo. Uma versão usada nunca muda: texto novo é versão nova (ADR 0007)."""

from __future__ import annotations

import hashlib
import re
from pathlib import Path

PROMPT_VERSION = "v5"

_DIR = Path(__file__).parent / "prompts"
_VERSION = re.compile(r"v\d{1,3}")


def _path(version: str) -> Path:
    if not _VERSION.fullmatch(version):
        raise FileNotFoundError(f"versão de prompt inválida: {version}")
    path = _DIR / f"{version}.md"
    if not path.is_file():
        raise FileNotFoundError(f"prompt {version} não existe")
    return path


def load_prompt(version: str = PROMPT_VERSION) -> str:
    return _path(version).read_text(encoding="utf-8")


def prompt_hash(version: str) -> str:
    """SHA-256 do texto, com quebras de linha normalizadas, para o teste de imutabilidade."""
    content = _path(version).read_bytes().replace(b"\r\n", b"\n")
    return hashlib.sha256(content).hexdigest()

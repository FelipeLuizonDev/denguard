"""Fixtures sintéticas da avaliação: indicadores de uma região fictícia e o nível esperado pela rubrica.

Cada fixture precisa ser coerente com as fórmulas do backend (`RegionIndicators`), para que o modelo receba
números que o sistema real poderia produzir.
"""

from __future__ import annotations

import json
from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from decimal import ROUND_HALF_UP, Decimal, InvalidOperation
from pathlib import Path

from denguard_agent.domain.result import AttentionLevel

FIXTURE_IDS = ("no-data", "few-reports", "growth", "decline", "pending-backlog", "mostly-dismissed", "stable",
               "no-previous")
WINDOWS = frozenset({7, 14, 30})

STATUSES = ("current.registered", "current.underReview", "current.inProgress", "current.resolved",
            "current.dismissed")
PENDING = STATUSES[:3]
REQUIRED = ("current.total", *STATUSES, "previous.total", "change.absolute", "open.now")
OPTIONAL = ("change.percent", "current.pendingShare", "current.dismissedShare", "open.oldestDays")
KNOWN = frozenset(REQUIRED + OPTIONAL)

_DIR = Path(__file__).parent / "fixtures"


class FixtureError(ValueError):
    """Fixture inexistente ou incoerente; a mensagem lista todos os problemas."""


@dataclass(frozen=True)
class Fixture:
    id: str
    description: str
    region: str
    window_days: int
    indicators: dict[str, Decimal]
    expected_level: AttentionLevel


def load_fixtures(ids: Sequence[str] | None = None) -> list[Fixture]:
    """Carrega as fixtures pedidas, na ordem pedida; sem lista, todas, na ordem de `FIXTURE_IDS`."""
    wanted = list(ids) if ids else list(FIXTURE_IDS)
    unknown = [item for item in wanted if item not in FIXTURE_IDS]
    if unknown:
        raise FixtureError(f"fixtures desconhecidas: {', '.join(unknown)}. Use: {', '.join(FIXTURE_IDS)}")
    return [parse_fixture(json.loads((_DIR / f"{item}.json").read_text(encoding="utf-8"))) for item in wanted]


def parse_fixture(data: Mapping) -> Fixture:
    """Valida metadados e coerência dos indicadores; com problema, levanta `FixtureError` com todos juntos."""
    errors: list[str] = []
    fixture_id = str(data.get("id") or "")
    if not fixture_id:
        errors.append("id: obrigatório")
    if data.get("windowDays") not in WINDOWS:
        errors.append("windowDays: deve ser 7, 14 ou 30")
    try:
        level = AttentionLevel(data.get("expectedLevel"))
    except ValueError:
        errors.append("expectedLevel: deve ser LOW, MODERATE, HIGH ou INSUFFICIENT")
        level = AttentionLevel.INSUFFICIENT
    indicators = _indicators(data.get("indicators") or [], errors)
    if not errors:
        _check_coherence(indicators, errors)
    if errors:
        raise FixtureError(f"fixture '{fixture_id}' inválida:\n- " + "\n- ".join(errors))
    return Fixture(fixture_id, str(data.get("description") or ""), str(data.get("region") or ""),
                   int(data["windowDays"]), indicators, level)


def _indicators(items: Sequence, errors: list[str]) -> dict[str, Decimal]:
    indicators: dict[str, Decimal] = {}
    for item in items:
        name = str(item.get("id"))
        if name not in KNOWN:
            errors.append(f"{name}: indicador desconhecido no backend")
            continue
        try:
            indicators[name] = Decimal(str(item.get("value")))
        except InvalidOperation:
            errors.append(f"{name}: valor não numérico")
    for name in REQUIRED:
        if name not in indicators:
            errors.append(f"{name}: obrigatório")
    return indicators


def _check_coherence(values: dict[str, Decimal], errors: list[str]) -> None:
    """Confere as fórmulas do backend: soma por status, variação, proporções e pendências abertas."""
    total = values["current.total"]
    previous = values["previous.total"]
    pending = sum(values[name] for name in PENDING)
    finalized = values["current.resolved"] + values["current.dismissed"]

    if sum(values[name] for name in STATUSES) != total:
        errors.append("current.total: difere da soma por status")
    if values["change.absolute"] != total - previous:
        errors.append("change.absolute: deve ser current.total - previous.total")
    _optional(values, errors, "change.percent", previous > 0, lambda: _ratio((total - previous) * 100, previous, 1),
              "previous.total > 0")
    _optional(values, errors, "current.pendingShare", total > 0, lambda: _ratio(pending, total, 2),
              "current.total > 0")
    _optional(values, errors, "current.dismissedShare", finalized > 0,
              lambda: _ratio(values["current.dismissed"], finalized, 2), "há denúncias finalizadas")
    if values["open.now"] < pending:
        errors.append("open.now: menor que as pendentes da janela")
    _optional(values, errors, "open.oldestDays", values["open.now"] > 0, None, "open.now > 0")


def _optional(values: dict[str, Decimal], errors: list[str], name: str, present: bool, expected, condition: str):
    if not present:
        if name in values:
            errors.append(f"{name}: deve estar ausente; o backend só o calcula quando {condition}")
        return
    if name not in values:
        errors.append(f"{name}: obrigatório quando {condition}")
    elif expected is not None and values[name] != expected():
        errors.append(f"{name}: deve ser {expected()}, pelas fórmulas do backend")


def _ratio(numerator: Decimal, denominator: Decimal, scale: int) -> Decimal:
    return (numerator / denominator).quantize(Decimal(1).scaleb(-scale), rounding=ROUND_HALF_UP)

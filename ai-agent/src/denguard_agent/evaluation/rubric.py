"""Rubrica de referência (T1.12, P1): o gabarito da avaliação, com as mesmas regras do prompt v2.

Usada só para avaliar o modelo. O worker nunca a aplica: em produção, quem escolhe o nível é o modelo.
"""

from __future__ import annotations

from collections.abc import Mapping
from decimal import Decimal

from denguard_agent.domain.result import AttentionLevel

MIN_REPORTS = 3


def expected_level(indicators: Mapping[str, Decimal]) -> AttentionLevel:
    """Aplica as regras em ordem; indicador ausente não satisfaz a regra que o usa."""

    def at_least(name: str, threshold: str) -> bool:
        value = indicators.get(name)
        return value is not None and value >= Decimal(threshold)

    if not at_least("current.total", str(MIN_REPORTS)):
        return AttentionLevel.INSUFFICIENT
    if (at_least("current.total", "15")
            or (at_least("change.percent", "100") and at_least("current.total", "6"))
            or (at_least("open.now", "10") and at_least("open.oldestDays", "14"))):
        level = AttentionLevel.HIGH
    elif at_least("current.total", "6") or at_least("change.absolute", "3") or at_least("open.oldestDays", "7"):
        level = AttentionLevel.MODERATE
    else:
        level = AttentionLevel.LOW
    if at_least("current.dismissedShare", "0.5") and at_least("current.dismissed", "3"):
        level = {AttentionLevel.HIGH: AttentionLevel.MODERATE}.get(level, AttentionLevel.LOW)
    return level

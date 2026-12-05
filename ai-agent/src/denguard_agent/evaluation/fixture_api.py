"""API interna simulada por uma fixture: o laço do agente roda igual à produção, só a fonte dos números muda.

As fatias das ferramentas repetem `AnalysisTool` do backend, e a regra mínima de denúncias repete o validador
do resultado. Se o backend mudar, este arquivo precisa acompanhar.
"""

from __future__ import annotations

from datetime import UTC, datetime, timedelta
from uuid import uuid4

from denguard_agent.clients.denguard_api import ResultRejected
from denguard_agent.domain.contract import ClaimedJob, ToolResult
from denguard_agent.evaluation.fixtures import Fixture
from denguard_agent.evaluation.rubric import MIN_REPORTS

# Fim fixo da janela, para que as execuções sejam comparáveis.
WINDOW_END = datetime(2026, 12, 1, 12, 0, tzinfo=UTC)
LEASE = timedelta(days=1)

TOOL_SLICES: dict[str, frozenset[str] | None] = {
    "region-summary": frozenset({"current.total", "current.registered", "current.underReview", "current.inProgress",
                                 "current.resolved", "current.dismissed", "open.now", "open.oldestDays"}),
    "compare-periods": frozenset({"current.total", "previous.total", "change.absolute", "change.percent"}),
    "indicators": None,
}
INSUFFICIENT_DATA = "com menos denúncias que o mínimo na janela, só INSUFFICIENT é aceito"


class FixtureApi:
    """Faz o papel de `DenguardApiClient` para uma fixture. Guarda as rotas chamadas e os resultados aceitos."""

    def __init__(self, fixture: Fixture, min_reports: int = MIN_REPORTS) -> None:
        self.fixture = fixture
        self._min_reports = min_reports
        self.tool_routes: list[str] = []
        self.results: list[dict] = []

    def job(self, run: int) -> ClaimedJob:
        start = WINDOW_END - timedelta(days=self.fixture.window_days)
        return ClaimedJob.model_validate({
            "id": f"fixture-{self.fixture.id}-{run}", "leaseToken": str(uuid4()),
            "leaseExpiresAt": (WINDOW_END + LEASE).isoformat(), "attempt": 1,
            "region": {"id": str(uuid4()), "name": self.fixture.region}, "windowDays": self.fixture.window_days,
            "windowStart": start.isoformat(), "windowEnd": WINDOW_END.isoformat()})

    def call_tool(self, job: ClaimedJob, route: str) -> ToolResult:
        if route not in TOOL_SLICES:
            raise ValueError(f"ferramenta desconhecida: {route}")
        wanted = TOOL_SLICES[route]
        self.tool_routes.append(route)
        indicators = [{"id": key, "value": value} for key, value in self.fixture.indicators.items()
                      if wanted is None or key in wanted]
        return ToolResult.model_validate({
            "region": job.region.model_dump(),
            "window": {"days": job.window_days, "start": job.window_start, "end": job.window_end,
                       "previousStart": job.window_start - timedelta(days=job.window_days)},
            "indicators": indicators})

    def submit_result(self, job: ClaimedJob, body: dict) -> None:
        total = self.fixture.indicators["current.total"]
        if total < self._min_reports and body.get("level") != "INSUFFICIENT":
            raise ResultRejected({"level": INSUFFICIENT_DATA})
        self.results.append(body)

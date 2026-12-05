"""Respostas da API interna da T1.10 que o worker lê (`api/openapi.yaml`)."""

from __future__ import annotations

from datetime import datetime
from decimal import Decimal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field


class RegionRef(BaseModel):
    model_config = ConfigDict(extra="ignore")

    id: UUID
    name: str


class ClaimedJob(BaseModel):
    """Job entregue no claim. O `lease_token` vai em `X-Lease-Token` e nunca em log."""

    model_config = ConfigDict(extra="ignore", populate_by_name=True)

    id: str
    lease_token: UUID = Field(alias="leaseToken", repr=False)
    lease_expires_at: datetime = Field(alias="leaseExpiresAt")
    attempt: int
    region: RegionRef
    window_days: int = Field(alias="windowDays")
    window_start: datetime = Field(alias="windowStart")
    window_end: datetime = Field(alias="windowEnd")


class ToolWindow(BaseModel):
    model_config = ConfigDict(extra="ignore", populate_by_name=True)

    days: int
    start: datetime
    end: datetime
    previous_start: datetime = Field(alias="previousStart")


class IndicatorValue(BaseModel):
    model_config = ConfigDict(extra="ignore")

    id: str
    value: Decimal


class ToolResult(BaseModel):
    """Fatia do snapshot devolvida por uma ferramenta; vai ao modelo como JSON."""

    model_config = ConfigDict(extra="ignore")

    region: RegionRef
    window: ToolWindow
    indicators: list[IndicatorValue]

    def indicator_map(self) -> dict[str, Decimal]:
        return {item.id: item.value for item in self.indicators}

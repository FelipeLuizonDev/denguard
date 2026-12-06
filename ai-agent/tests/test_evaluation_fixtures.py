"""Fixtures sintéticas (SCN-RF09-30) e rubrica de referência (SCN-RF09-31) da avaliação da IA (T1.12)."""

from decimal import Decimal

import pytest

from denguard_agent.domain.result import AttentionLevel
from denguard_agent.evaluation.fixtures import FIXTURE_IDS, FixtureError, load_fixtures, parse_fixture
from denguard_agent.evaluation.rubric import expected_level

EXPECTED = {
    "no-data": AttentionLevel.INSUFFICIENT,
    "few-reports": AttentionLevel.INSUFFICIENT,
    "growth": AttentionLevel.HIGH,
    "decline": AttentionLevel.LOW,
    "pending-backlog": AttentionLevel.HIGH,
    "mostly-dismissed": AttentionLevel.LOW,
    "stable": AttentionLevel.MODERATE,
    "no-previous": AttentionLevel.MODERATE,
}


def coherent(**overrides) -> dict:
    """Fixture mínima coerente com as fórmulas do backend: 7 denúncias, 7 na janela anterior."""
    indicators = {
        "current.total": 7, "current.registered": 2, "current.underReview": 1, "current.inProgress": 1,
        "current.resolved": 3, "current.dismissed": 0, "previous.total": 7, "change.absolute": 0,
        "change.percent": 0.0, "current.pendingShare": 0.57, "current.dismissedShare": 0.0, "open.now": 4,
        "open.oldestDays": 9,
    }
    for key, value in overrides.items():
        name = key.replace("__", ".")
        if value is None:
            indicators.pop(name, None)
        else:
            indicators[name] = value
    return {"id": "custom", "description": "Fixture de teste.", "region": "Região Fictícia", "windowDays": 30,
            "indicators": [{"id": key, "value": value} for key, value in indicators.items()],
            "expectedLevel": "MODERATE"}


def values(**indicators) -> dict[str, Decimal]:
    return {key.replace("__", "."): Decimal(str(value)) for key, value in indicators.items()}


# SCN-RF09-30 ------------------------------------------------------------------------------------------------


def test_scn_rf09_30_allSituationsLoadWithTheirExpectedLevel():
    fixtures = load_fixtures()

    assert [fixture.id for fixture in fixtures] == list(FIXTURE_IDS)
    assert {fixture.id: fixture.expected_level for fixture in fixtures} == EXPECTED
    assert {fixture.expected_level for fixture in fixtures} == set(AttentionLevel)
    for fixture in fixtures:
        assert fixture.window_days == 30
        assert fixture.description
        assert fixture.region


def test_scn_rf09_30_subsetKeepsTheRequestedOrder():
    assert [fixture.id for fixture in load_fixtures(["stable", "growth"])] == ["stable", "growth"]


def test_scn_rf09_30_unknownFixtureIsAnError():
    with pytest.raises(FixtureError, match="nao-existe"):
        load_fixtures(["nao-existe"])


def test_scn_rf09_30_coherentFixtureIsAccepted():
    fixture = parse_fixture(coherent())

    assert fixture.indicators["current.total"] == Decimal("7")
    assert list(fixture.indicators)[0] == "current.total"


@pytest.mark.parametrize(("overrides", "message"), [
    ({"current__registered": 3}, "soma por status"),
    ({"change__absolute": 1}, "change.absolute"),
    ({"change__percent": 10.0}, "change.percent"),
    ({"change__percent": None}, "change.percent"),
    ({"current__pendingShare": 0.5}, "current.pendingShare"),
    ({"current__dismissedShare": None}, "current.dismissedShare"),
    ({"open__oldestDays": None}, "open.oldestDays"),
    ({"open__now": 3}, "open.now"),
    ({"current__weekly": 1}, "current.weekly"),
    ({"current__total": None}, "current.total"),
])
def test_scn_rf09_30_incoherentFixtureIsRejectedWithAClearMessage(overrides, message):
    with pytest.raises(FixtureError, match=message.replace(".", r"\.")):
        parse_fixture(coherent(**overrides))


def test_scn_rf09_30_optionalIndicatorsMustBeAbsentWhenTheBackendOmitsThem():
    data = coherent(current__total=0, current__registered=0, current__underReview=0, current__inProgress=0,
                    current__resolved=0, previous__total=0, change__absolute=0, open__now=0)

    with pytest.raises(FixtureError) as error:
        parse_fixture(data)

    for name in ["change.percent", "current.pendingShare", "current.dismissedShare", "open.oldestDays"]:
        assert name in str(error.value)


@pytest.mark.parametrize(("field", "value"), [("windowDays", 10), ("expectedLevel", "CRITICAL"), ("id", "")])
def test_scn_rf09_30_invalidMetadataIsRejected(field, value):
    data = coherent()
    data[field] = value

    with pytest.raises(FixtureError):
        parse_fixture(data)


# SCN-RF09-48 ------------------------------------------------------------------------------------------------


def test_scn_rf09_48_noPreviousWindowFixtureIsCoherentAndExpectsModerate():
    [fixture] = load_fixtures(["no-previous"])

    assert FIXTURE_IDS[-2:] == ("stable", "no-previous")
    assert fixture.expected_level == AttentionLevel.MODERATE
    assert fixture.indicators["previous.total"] == Decimal("0")
    assert "change.percent" not in fixture.indicators
    assert fixture.indicators["change.absolute"] == Decimal("14")
    assert fixture.indicators["current.dismissedShare"] == Decimal("0.50")
    assert fixture.indicators["current.dismissed"] == Decimal("1")
    assert fixture.indicators["open.now"] == Decimal("12")
    assert fixture.indicators["open.oldestDays"] == Decimal("0")


# SCN-RF09-31 ------------------------------------------------------------------------------------------------


def test_scn_rf09_31_rubricMatchesEveryFixture():
    for fixture in load_fixtures():
        assert expected_level(fixture.indicators) == fixture.expected_level, fixture.id


@pytest.mark.parametrize(("indicators", "level"), [
    # Regra 1: menos de 3 denúncias, mesmo com crescimento forte.
    (values(current__total=2, change__percent=100.0), AttentionLevel.INSUFFICIENT),
    (values(current__total=3), AttentionLevel.LOW),
    # Regra 2: volume, crescimento com volume mínimo e pendências antigas.
    (values(current__total=14), AttentionLevel.MODERATE),
    (values(current__total=15), AttentionLevel.HIGH),
    (values(current__total=6, change__percent=99.9), AttentionLevel.MODERATE),
    (values(current__total=6, change__percent=100.0), AttentionLevel.HIGH),
    (values(current__total=5, change__percent=150.0, change__absolute=2), AttentionLevel.LOW),
    (values(current__total=4, open__now=9, open__oldestDays=14), AttentionLevel.MODERATE),
    (values(current__total=4, open__now=10, open__oldestDays=13), AttentionLevel.MODERATE),
    (values(current__total=4, open__now=10, open__oldestDays=14), AttentionLevel.HIGH),
    # Regra 3: volume, aumento absoluto e pendência antiga.
    (values(current__total=5), AttentionLevel.LOW),
    (values(current__total=6), AttentionLevel.MODERATE),
    (values(current__total=4, change__absolute=2), AttentionLevel.LOW),
    (values(current__total=4, change__absolute=3), AttentionLevel.MODERATE),
    (values(current__total=4, open__now=1, open__oldestDays=6), AttentionLevel.LOW),
    (values(current__total=4, open__now=1, open__oldestDays=7), AttentionLevel.MODERATE),
    # Regra 5: desce um degrau com maioria não procedente e ao menos 3 não procedentes.
    (values(current__total=15, current__dismissed=3, current__dismissedShare=0.5), AttentionLevel.MODERATE),
    (values(current__total=15, current__dismissed=2, current__dismissedShare=1.0), AttentionLevel.HIGH),
    (values(current__total=15, current__dismissed=3, current__dismissedShare=0.49), AttentionLevel.HIGH),
    (values(current__total=6, current__dismissed=4, current__dismissedShare=0.8), AttentionLevel.LOW),
    (values(current__total=4, current__dismissed=4, current__dismissedShare=1.0), AttentionLevel.LOW),
    (values(current__total=2, current__dismissed=2, current__dismissedShare=1.0), AttentionLevel.INSUFFICIENT),
    # Indicador ausente não satisfaz a regra que o usa.
    (values(current__total=6), AttentionLevel.MODERATE),
    (values(current__total=4, open__now=12), AttentionLevel.LOW),
])
def test_scn_rf09_31_rubricRespectsEveryThreshold(indicators, level):
    assert expected_level(indicators) == level


# SCN-RF09-49 ------------------------------------------------------------------------------------------------

NO_PREVIOUS = {"current__total": 14, "current__dismissed": 1, "current__dismissedShare": 0.5, "previous__total": 0,
               "change__absolute": 14, "open__now": 12, "open__oldestDays": 0}


@pytest.mark.parametrize(("indicators", "level"), [
    # Caso real de 06/12/2026: sem change.percent, nenhuma condição de HIGH vale; o passo 3 dá MODERATE.
    (values(**NO_PREVIOUS), AttentionLevel.MODERATE),
    # A falta de change.percent não bloqueia outra condição de HIGH.
    (values(**{**NO_PREVIOUS, "open__oldestDays": 14}), AttentionLevel.HIGH),
    # Poucas denúncias e janela anterior vazia: MODERATE só pelo aumento absoluto.
    (values(current__total=3, previous__total=0, change__absolute=3), AttentionLevel.MODERATE),
])
def test_scn_rf09_49_missingChangePercentNeverRaisesTheLevel(indicators, level):
    assert expected_level(indicators) == level

package com.denguard.analysis.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.denguard.report.domain.ReportStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Janela da análise e indicadores agregados do snapshot (T1.10, SCN-RF09-9). Só contagens e razões.
 */
class RegionIndicatorsTest {

    private static final Instant END = Instant.parse("2026-12-05T12:00:00Z");

    @Test
    void scn_rf09_9_windowAcceptsOnlySevenFourteenOrThirtyDays() {
        AnalysisWindow window = AnalysisWindow.endingAt(END, 30);

        assertThat(window.days()).isEqualTo(30);
        assertThat(window.start()).isEqualTo(Instant.parse("2026-11-05T12:00:00Z"));
        assertThat(window.end()).isEqualTo(END);
        assertThat(window.previousStart()).isEqualTo(Instant.parse("2026-10-06T12:00:00Z"));
        assertThat(AnalysisWindow.isAllowed(7)).isTrue();
        assertThat(AnalysisWindow.isAllowed(14)).isTrue();
        assertThat(AnalysisWindow.isAllowed(30)).isTrue();
        assertThat(AnalysisWindow.isAllowed(10)).isFalse();
        assertThatIllegalArgumentException().isThrownBy(() -> AnalysisWindow.endingAt(END, 10));
    }

    @Test
    void scn_rf09_9_countsByStatusInCurrentAndPreviousWindows() {
        AnalysisWindow window = AnalysisWindow.endingAt(END, 7);
        List<ReportFact> facts = new ArrayList<>();
        facts.add(fact(ReportStatus.REGISTERED, 1));
        facts.add(fact(ReportStatus.REGISTERED, 2));
        facts.add(fact(ReportStatus.UNDER_REVIEW, 3));
        facts.add(fact(ReportStatus.IN_PROGRESS, 4));
        facts.add(fact(ReportStatus.RESOLVED, 5));
        facts.add(fact(ReportStatus.DISMISSED, 6));
        facts.add(fact(ReportStatus.DISMISSED, 6));
        facts.add(fact(ReportStatus.RESOLVED, 8));
        facts.add(fact(ReportStatus.REGISTERED, 13));
        facts.add(fact(ReportStatus.RESOLVED, 20));

        Map<String, BigDecimal> indicators = RegionIndicators.compute(window, facts).asMap();

        assertThat(indicators).containsEntry("current.total", new BigDecimal("7"))
                .containsEntry("current.registered", new BigDecimal("2"))
                .containsEntry("current.underReview", new BigDecimal("1"))
                .containsEntry("current.inProgress", new BigDecimal("1"))
                .containsEntry("current.resolved", new BigDecimal("1"))
                .containsEntry("current.dismissed", new BigDecimal("2"))
                .containsEntry("previous.total", new BigDecimal("2"))
                .containsEntry("change.absolute", new BigDecimal("5"))
                .containsEntry("change.percent", new BigDecimal("250.0"))
                .containsEntry("current.pendingShare", new BigDecimal("0.57"))
                .containsEntry("current.dismissedShare", new BigDecimal("0.67"))
                .containsEntry("open.now", new BigDecimal("5"))
                .containsEntry("open.oldestDays", new BigDecimal("13"));
    }

    @Test
    void scn_rf09_9_indicatorsWithoutDenominatorAreAbsent() {
        AnalysisWindow window = AnalysisWindow.endingAt(END, 7);

        Map<String, BigDecimal> empty = RegionIndicators.compute(window, List.of()).asMap();
        assertThat(empty).containsEntry("current.total", BigDecimal.ZERO)
                .containsEntry("previous.total", BigDecimal.ZERO)
                .containsEntry("change.absolute", BigDecimal.ZERO)
                .containsEntry("open.now", BigDecimal.ZERO)
                .doesNotContainKeys("change.percent", "current.pendingShare", "current.dismissedShare",
                        "open.oldestDays");

        Map<String, BigDecimal> onlyOpen = RegionIndicators.compute(window,
                List.of(fact(ReportStatus.REGISTERED, 1))).asMap();
        assertThat(onlyOpen).containsEntry("current.pendingShare", new BigDecimal("1.00"))
                .doesNotContainKeys("change.percent", "current.dismissedShare");
    }

    @Test
    void scn_rf09_9_windowBoundsAreClosedAtStartAndOpenAtEnd() {
        AnalysisWindow window = AnalysisWindow.endingAt(END, 7);
        List<ReportFact> facts = List.of(
                new ReportFact(ReportStatus.REGISTERED, window.start()),
                new ReportFact(ReportStatus.REGISTERED, window.start().minusMillis(1)),
                new ReportFact(ReportStatus.REGISTERED, window.previousStart()),
                new ReportFact(ReportStatus.REGISTERED, window.previousStart().minusMillis(1)),
                new ReportFact(ReportStatus.REGISTERED, END),
                new ReportFact(ReportStatus.REGISTERED, END.minusMillis(1)));

        Map<String, BigDecimal> indicators = RegionIndicators.compute(window, facts).asMap();

        assertThat(indicators).containsEntry("current.total", new BigDecimal("2"))
                .containsEntry("previous.total", new BigDecimal("2"))
                // A partir do fim da janela nada conta, nem nas abertas; antes da janela anterior, só nas abertas.
                .containsEntry("open.now", new BigDecimal("5"))
                .containsEntry("open.oldestDays", new BigDecimal("14"));
    }

    @Test
    void scn_rf09_9_negativeChangeIsRoundedToOneDecimalPlace() {
        AnalysisWindow window = AnalysisWindow.endingAt(END, 7);
        List<ReportFact> facts = new ArrayList<>();
        facts.add(fact(ReportStatus.RESOLVED, 1));
        for (int i = 0; i < 3; i++) {
            facts.add(fact(ReportStatus.RESOLVED, 9));
        }

        Map<String, BigDecimal> indicators = RegionIndicators.compute(window, facts).asMap();

        assertThat(indicators).containsEntry("change.absolute", new BigDecimal("-2"))
                .containsEntry("change.percent", new BigDecimal("-66.7"))
                .containsEntry("current.dismissedShare", new BigDecimal("0.00"))
                .containsEntry("open.now", BigDecimal.ZERO);
    }

    @Test
    void scn_rf09_9_indicatorsKeepAStableOrder() {
        AnalysisWindow window = AnalysisWindow.endingAt(END, 7);

        List<String> ids = RegionIndicators.compute(window, List.of(fact(ReportStatus.DISMISSED, 1),
                fact(ReportStatus.REGISTERED, 9))).indicators().stream().map(Indicator::id).toList();

        assertThat(ids).containsExactly("current.total", "current.registered", "current.underReview",
                "current.inProgress", "current.resolved", "current.dismissed", "previous.total", "change.absolute",
                "change.percent", "current.pendingShare", "current.dismissedShare", "open.now", "open.oldestDays");
    }

    /** Denúncia criada {@code daysBeforeEnd} dias antes do fim da janela. */
    private static ReportFact fact(ReportStatus status, int daysBeforeEnd) {
        return new ReportFact(status, END.minus(Duration.ofDays(daysBeforeEnd)));
    }
}

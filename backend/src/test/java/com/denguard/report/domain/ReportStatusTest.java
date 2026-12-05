package com.denguard.report.domain;

import static com.denguard.report.domain.ReportStatus.DISMISSED;
import static com.denguard.report.domain.ReportStatus.IN_PROGRESS;
import static com.denguard.report.domain.ReportStatus.REGISTERED;
import static com.denguard.report.domain.ReportStatus.RESOLVED;
import static com.denguard.report.domain.ReportStatus.UNDER_REVIEW;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Máquina de status do ADR 0003 (T1.08), sem Spring.
 */
class ReportStatusTest {

    private static final Map<ReportStatus, Set<ReportStatus>> ALLOWED = Map.of(
            REGISTERED, EnumSet.of(UNDER_REVIEW),
            UNDER_REVIEW, EnumSet.of(IN_PROGRESS, DISMISSED),
            IN_PROGRESS, EnumSet.of(RESOLVED, DISMISSED),
            RESOLVED, EnumSet.noneOf(ReportStatus.class),
            DISMISSED, EnumSet.noneOf(ReportStatus.class));

    @Test
    void scn_rf07_3_onlyAdr0003TransitionsAreAllowed() {
        for (ReportStatus from : ReportStatus.values()) {
            for (ReportStatus to : ReportStatus.values()) {
                assertThat(from.canTransitionTo(to)).as(from + " -> " + to)
                        .isEqualTo(ALLOWED.get(from).contains(to));
            }
        }
        assertThat(REGISTERED.canTransitionTo(null)).isFalse();
    }

    @Test
    void scn_rf07_2_fullFlowAndDismissalPaths() {
        assertThat(REGISTERED.canTransitionTo(UNDER_REVIEW)).isTrue();
        assertThat(UNDER_REVIEW.canTransitionTo(IN_PROGRESS)).isTrue();
        assertThat(IN_PROGRESS.canTransitionTo(RESOLVED)).isTrue();
        assertThat(UNDER_REVIEW.canTransitionTo(DISMISSED)).isTrue();
        assertThat(IN_PROGRESS.canTransitionTo(DISMISSED)).isTrue();
    }

    @Test
    void scn_rf15_2_finalStatesAcceptNoChange() {
        assertThat(EnumSet.allOf(ReportStatus.class)).filteredOn(ReportStatus::isFinal)
                .containsExactlyInAnyOrder(RESOLVED, DISMISSED);
    }
}

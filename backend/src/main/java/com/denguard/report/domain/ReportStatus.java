package com.denguard.report.domain;

/**
 * Status da denúncia (ADR 0003). A denúncia nasce {@link #REGISTERED}; {@link #RESOLVED} e {@link #DISMISSED}
 * são finais.
 *
 * <pre>
 * REGISTERED -> UNDER_REVIEW -> IN_PROGRESS -> RESOLVED
 *                    |               |
 *                    +-> DISMISSED <-+
 * </pre>
 */
public enum ReportStatus {
    REGISTERED,
    UNDER_REVIEW,
    IN_PROGRESS,
    RESOLVED,
    DISMISSED;

    /** Se a mudança deste status para {@code target} é permitida; mudar para o mesmo status não é. */
    public boolean canTransitionTo(ReportStatus target) {
        if (target == null) {
            return false;
        }
        return switch (this) {
            case REGISTERED -> target == UNDER_REVIEW;
            case UNDER_REVIEW -> target == IN_PROGRESS || target == DISMISSED;
            case IN_PROGRESS -> target == RESOLVED || target == DISMISSED;
            case RESOLVED, DISMISSED -> false;
        };
    }

    /** Status que não aceita nenhuma mudança. */
    public boolean isFinal() {
        return this == RESOLVED || this == DISMISSED;
    }
}

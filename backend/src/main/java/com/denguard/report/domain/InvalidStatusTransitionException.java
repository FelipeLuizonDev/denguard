package com.denguard.report.domain;

/**
 * Mudança de status recusada pela máquina do ADR 0003. O service a traduz para
 * {@code INVALID_STATUS_TRANSITION} (409).
 */
public class InvalidStatusTransitionException extends RuntimeException {

    private final ReportStatus from;
    private final ReportStatus to;

    public InvalidStatusTransitionException(ReportStatus from, ReportStatus to) {
        super("Transição de status não permitida: " + from + " -> " + to);
        this.from = from;
        this.to = to;
    }

    public ReportStatus from() {
        return from;
    }

    public ReportStatus to() {
        return to;
    }
}

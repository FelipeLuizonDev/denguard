package com.denguard.report.domain;

/**
 * Status da denúncia (ADR 0003). A denúncia nasce {@link #REGISTERED}; as transições permitidas
 * entram com o atendimento (T1.08). {@link #RESOLVED} e {@link #DISMISSED} são finais.
 */
public enum ReportStatus {
    REGISTERED,
    UNDER_REVIEW,
    IN_PROGRESS,
    RESOLVED,
    DISMISSED
}

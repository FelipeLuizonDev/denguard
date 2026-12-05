package com.denguard.analysis.domain;

/**
 * Estado do job de análise (ADR 0006): {@code PENDING → RUNNING → COMPLETED | FAILED}; um {@code RUNNING} volta a
 * {@code PENDING} em falha que pode ser repetida. {@code COMPLETED} e {@code FAILED} são finais.
 */
public enum AnalysisStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED
}

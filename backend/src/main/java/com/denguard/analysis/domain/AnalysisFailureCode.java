package com.denguard.analysis.domain;

/**
 * Motivo de uma análise {@code FAILED}. O worker relata os quatro primeiros; {@link #LEASE_EXPIRED} é só do
 * servidor, quando as tentativas acabam sem o worker concluir dentro do lease.
 */
public enum AnalysisFailureCode {
    WORKER_ERROR,
    INVALID_OUTPUT,
    TIMEOUT,
    MODEL_UNAVAILABLE,
    LEASE_EXPIRED;

    /** Indica se o worker pode relatar este código. */
    public boolean reportableByWorker() {
        return this != LEASE_EXPIRED;
    }
}

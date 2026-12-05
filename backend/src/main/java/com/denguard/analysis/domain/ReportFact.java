package com.denguard.analysis.domain;

import com.denguard.report.domain.ReportStatus;
import java.time.Instant;
import java.util.Objects;

/**
 * O que a análise sabe de uma denúncia: só o status atual e a data de criação. Nada de texto, autor ou local.
 */
public record ReportFact(ReportStatus status, Instant createdAt) {

    public ReportFact {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
    }
}

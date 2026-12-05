package com.denguard.analysis.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Job entregue ao worker no claim. O {@code leaseToken} vai no cabeçalho {@code X-Lease-Token} das chamadas
 * seguintes sobre o job.
 */
public record AnalysisClaimResponse(
        UUID id,
        UUID leaseToken,
        Instant leaseExpiresAt,
        int attempt,
        AnalysisRegionResponse region,
        int windowDays,
        Instant windowStart,
        Instant windowEnd) {

    /** Nunca expõe o token do lease em logs. */
    @Override
    public String toString() {
        return "AnalysisClaimResponse[id=" + id + ", leaseToken=***, attempt=" + attempt + "]";
    }
}

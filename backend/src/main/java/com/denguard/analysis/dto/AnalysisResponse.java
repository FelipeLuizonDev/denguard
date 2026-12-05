package com.denguard.analysis.dto;

import com.denguard.analysis.domain.AnalysisStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Análise na visão do agente. Não expõe quem pediu, o token nem o fim do lease. {@code indicators} só existe
 * depois do primeiro claim; {@code result} só em {@code COMPLETED}; {@code failure} só em {@code FAILED}.
 */
public record AnalysisResponse(
        UUID id,
        AnalysisRegionResponse region,
        int windowDays,
        Instant windowStart,
        Instant windowEnd,
        AnalysisStatus status,
        int attempts,
        Instant requestedAt,
        Instant completedAt,
        List<IndicatorResponse> indicators,
        AnalysisResultResponse result,
        AnalysisFailureResponse failure) {
}

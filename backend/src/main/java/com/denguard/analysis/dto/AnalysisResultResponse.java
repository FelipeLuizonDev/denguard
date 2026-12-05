package com.denguard.analysis.dto;

import com.denguard.analysis.domain.AttentionLevel;
import java.time.Instant;
import java.util.List;

/**
 * Resultado da análise, com a procedência gravada pelo backend ({@code generatedAt}, modelo e versão do prompt).
 */
public record AnalysisResultResponse(
        AttentionLevel level,
        String justification,
        List<EvidenceResponse> evidence,
        List<String> limitations,
        List<String> recommendations,
        Instant generatedAt,
        String model,
        String promptVersion) {
}

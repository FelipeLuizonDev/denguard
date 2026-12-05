package com.denguard.analysis.domain;

import java.util.List;
import java.util.Map;

/**
 * Resultado como chega do worker, ainda não validado. {@code unknownFields} guarda campos fora do contrato (por
 * exemplo, uma "confiança" inventada), que são recusados junto dos demais erros.
 */
public record AnalysisResultDraft(
        String level,
        String justification,
        List<EvidenceDraft> evidence,
        List<String> limitations,
        List<String> recommendations,
        String model,
        String promptVersion,
        Map<String, Object> unknownFields) {
}

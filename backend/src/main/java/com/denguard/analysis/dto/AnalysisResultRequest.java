package com.denguard.analysis.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resultado entregue pelo worker. Campos fora do contrato (por exemplo, {@code confidence}) caem em
 * {@code unknownFields} e são recusados junto dos demais erros de validação.
 */
public record AnalysisResultRequest(
        String level,
        String justification,
        List<EvidenceRequest> evidence,
        List<String> limitations,
        List<String> recommendations,
        String model,
        String promptVersion,
        @JsonAnySetter Map<String, Object> unknownFields) {

    public AnalysisResultRequest {
        unknownFields = unknownFields == null ? new LinkedHashMap<>() : unknownFields;
    }
}

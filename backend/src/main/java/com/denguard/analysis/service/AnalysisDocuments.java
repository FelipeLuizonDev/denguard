package com.denguard.analysis.service;

import com.denguard.analysis.domain.AiAnalysis;
import com.denguard.analysis.domain.AttentionLevel;
import com.denguard.analysis.domain.Indicator;
import com.denguard.analysis.domain.RegionIndicators;
import com.denguard.analysis.dto.AnalysisFailureResponse;
import com.denguard.analysis.dto.AnalysisRegionResponse;
import com.denguard.analysis.dto.AnalysisResponse;
import com.denguard.analysis.dto.AnalysisResultResponse;
import com.denguard.analysis.dto.AnalysisWindowResponse;
import com.denguard.analysis.dto.EvidenceResponse;
import com.denguard.analysis.dto.IndicatorResponse;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Formato JSON do snapshot e do resultado gravados em {@code ai_analyses} (JSONB), e a montagem da resposta ao
 * agente a partir deles.
 */
@Component
public class AnalysisDocuments {

    /** Snapshot congelado no primeiro claim: só região, janela e números agregados. */
    public record Snapshot(AnalysisRegionResponse region, AnalysisWindowResponse window,
            List<IndicatorResponse> indicators) {

        /** Indicadores no tipo do domínio, na ordem gravada. */
        public List<Indicator> domainIndicators() {
            return indicators.stream().map(item -> new Indicator(item.id(), item.value())).toList();
        }
    }

    /** Resultado aceito; a procedência fica em colunas próprias. */
    public record Result(AttentionLevel level, String justification, List<EvidenceResponse> evidence,
            List<String> limitations, List<String> recommendations) {
    }

    private final ObjectMapper objectMapper;

    public AnalysisDocuments(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String write(Object document) {
        return objectMapper.writeValueAsString(document);
    }

    /** Snapshot novo do job, a partir dos indicadores calculados; a região precisa estar carregada. */
    public Snapshot snapshot(AiAnalysis analysis, RegionIndicators indicators) {
        return new Snapshot(AnalysisRegionResponse.from(analysis.getRegion()),
                AnalysisWindowResponse.from(analysis.window()),
                indicators.indicators().stream().map(item -> new IndicatorResponse(item.id(), item.value()))
                        .toList());
    }

    public Snapshot snapshot(AiAnalysis analysis) {
        return analysis.getDataSnapshot() == null ? null
                : objectMapper.readValue(analysis.getDataSnapshot(), Snapshot.class);
    }

    /** Resposta ao agente; a região precisa estar carregada. */
    public AnalysisResponse response(AiAnalysis analysis) {
        Snapshot snapshot = snapshot(analysis);
        AnalysisResultResponse result = null;
        if (analysis.getResult() != null) {
            Result document = objectMapper.readValue(analysis.getResult(), Result.class);
            result = new AnalysisResultResponse(document.level(), document.justification(), document.evidence(),
                    document.limitations(), document.recommendations(), analysis.getGeneratedAt(),
                    analysis.getModel(), analysis.getPromptVersion());
        }
        AnalysisFailureResponse failure = analysis.getFailureCode() == null ? null
                : new AnalysisFailureResponse(analysis.getFailureCode(), analysis.getFailureMessage());
        return new AnalysisResponse(
                analysis.getId(),
                AnalysisRegionResponse.from(analysis.getRegion()),
                analysis.getWindowDays(),
                analysis.getWindowStart(),
                analysis.getWindowEnd(),
                analysis.getStatus(),
                analysis.getAttempts(),
                analysis.getRequestedAt(),
                analysis.getCompletedAt(),
                snapshot == null ? null : snapshot.indicators(),
                result,
                failure);
    }
}

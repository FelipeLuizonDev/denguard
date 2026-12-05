package com.denguard.analysis.dto;

import java.util.List;

/**
 * Resposta de uma ferramenta do worker: região, janela e a fatia de indicadores do snapshot. Cada indicador pode
 * ser citado como evidência pelo seu {@code id}.
 */
public record AnalysisToolResponse(
        AnalysisRegionResponse region,
        AnalysisWindowResponse window,
        List<IndicatorResponse> indicators) {
}

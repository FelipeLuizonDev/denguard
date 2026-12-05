package com.denguard.analysis.dto;

import com.denguard.analysis.domain.AnalysisWindow;
import java.time.Instant;

/**
 * Janela da análise e início da janela anterior, usada na comparação.
 */
public record AnalysisWindowResponse(int days, Instant start, Instant end, Instant previousStart) {

    public static AnalysisWindowResponse from(AnalysisWindow window) {
        return new AnalysisWindowResponse(window.days(), window.start(), window.end(), window.previousStart());
    }
}

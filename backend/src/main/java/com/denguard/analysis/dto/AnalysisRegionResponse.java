package com.denguard.analysis.dto;

import com.denguard.region.domain.Region;
import java.util.UUID;

/**
 * Região da análise.
 */
public record AnalysisRegionResponse(UUID id, String name) {

    public static AnalysisRegionResponse from(Region region) {
        return new AnalysisRegionResponse(region.getId(), region.getName());
    }
}

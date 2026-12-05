package com.denguard.region.dto;

import com.denguard.region.domain.Region;
import java.util.UUID;

/**
 * Região atendida, como exposta na rota pública: identificador, nome e limites.
 */
public record RegionResponse(UUID id, String name, RegionBoundsResponse bounds) {

    public static RegionResponse from(Region region) {
        return new RegionResponse(region.getId(), region.getName(), new RegionBoundsResponse(
                region.getLatMin(), region.getLatMax(), region.getLonMin(), region.getLonMax()));
    }
}

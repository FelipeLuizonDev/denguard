package com.denguard.report.dto;

import com.denguard.report.domain.ApproximateCoordinate;
import com.denguard.report.domain.Report;
import com.denguard.report.domain.ReportStatus;
import java.util.UUID;

/**
 * Ponto do mapa público (RF04, RNF10). Só o identificador público, a região, as coordenadas aproximadas e o
 * status: nada de autor, ID interno, descrição, foto, datas ou coordenada exata.
 */
public record PublicMapPointResponse(
        UUID publicId,
        Region region,
        double latitude,
        double longitude,
        ReportStatus status) {

    /** Região do ponto. Tipo próprio do público, para campos novos de outras visões não vazarem aqui. */
    public record Region(UUID id, String name) {
    }

    public static PublicMapPointResponse from(Report report) {
        return new PublicMapPointResponse(
                report.getPublicId(),
                new Region(report.getRegion().getId(), report.getRegion().getName()),
                ApproximateCoordinate.round(report.getLatitude()),
                ApproximateCoordinate.round(report.getLongitude()),
                report.getStatus());
    }
}

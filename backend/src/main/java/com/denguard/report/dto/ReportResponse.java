package com.denguard.report.dto;

import com.denguard.report.domain.Report;
import com.denguard.report.domain.ReportStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * Denúncia como vista pelo autor e, por enquanto, pelo agente (a visão própria do agente vem na T1.08).
 * Não expõe a chave da foto, o autor, a {@code version} nem o {@code publicId} do mapa público.
 */
public record ReportResponse(
        UUID id,
        ReportStatus status,
        ReportRegionResponse region,
        String description,
        double latitude,
        double longitude,
        String photoUrl,
        Instant createdAt,
        Instant updatedAt) {

    public static ReportResponse from(Report report) {
        return new ReportResponse(
                report.getId(),
                report.getStatus(),
                new ReportRegionResponse(report.getRegion().getId(), report.getRegion().getName()),
                report.getDescription(),
                report.getLatitude(),
                report.getLongitude(),
                photoUrl(report.getId()),
                report.getCreatedAt(),
                report.getUpdatedAt());
    }

    /** Caminho relativo da foto, para não depender do host atrás de proxy ou HTTPS. */
    private static String photoUrl(UUID id) {
        return "/api/reports/" + id + "/photo";
    }
}

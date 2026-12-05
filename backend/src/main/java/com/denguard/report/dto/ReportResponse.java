package com.denguard.report.dto;

import com.denguard.report.domain.Report;
import com.denguard.report.domain.ReportStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * Denúncia como vista pelo autor. Não expõe a chave da foto nem o {@code publicId} do mapa público.
 */
public record ReportResponse(
        UUID id,
        ReportStatus status,
        ReportRegionResponse region,
        String description,
        double latitude,
        double longitude,
        Instant createdAt) {

    public static ReportResponse from(Report report) {
        return new ReportResponse(
                report.getId(),
                report.getStatus(),
                new ReportRegionResponse(report.getRegion().getId(), report.getRegion().getName()),
                report.getDescription(),
                report.getLatitude(),
                report.getLongitude(),
                report.getCreatedAt());
    }
}

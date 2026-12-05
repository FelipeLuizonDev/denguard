package com.denguard.report.dto;

import com.denguard.report.domain.Report;
import com.denguard.report.domain.ReportStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * Denúncia como vista pelo agente: o conteúdo de {@link ReportResponse} mais a {@code version}, que o agente
 * devolve no {@code PATCH} de status (ADR 0003). Não expõe o autor, a chave da foto nem o {@code publicId}.
 */
public record AgentReportResponse(
        UUID id,
        ReportStatus status,
        ReportRegionResponse region,
        String description,
        double latitude,
        double longitude,
        String photoUrl,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    public static AgentReportResponse from(Report report) {
        ReportResponse base = ReportResponse.from(report);
        return new AgentReportResponse(base.id(), base.status(), base.region(), base.description(), base.latitude(),
                base.longitude(), base.photoUrl(), base.createdAt(), base.updatedAt(), report.getVersion());
    }
}

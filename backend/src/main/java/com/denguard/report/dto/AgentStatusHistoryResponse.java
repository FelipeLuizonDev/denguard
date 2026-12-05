package com.denguard.report.dto;

import com.denguard.report.domain.ReportStatus;
import com.denguard.report.domain.StatusHistory;
import java.time.Instant;
import java.util.UUID;

/**
 * Mudança de status como vista pelo agente: com o ID do agente responsável (sem nome nem e-mail).
 */
public record AgentStatusHistoryResponse(ReportStatus previousStatus, ReportStatus newStatus, String note,
        UUID responsibleId, Instant createdAt) implements StatusHistoryEntryResponse {

    public static AgentStatusHistoryResponse from(StatusHistory history) {
        return new AgentStatusHistoryResponse(history.getPreviousStatus(), history.getNewStatus(), history.getNote(),
                history.getResponsibleId(), history.getCreatedAt());
    }
}

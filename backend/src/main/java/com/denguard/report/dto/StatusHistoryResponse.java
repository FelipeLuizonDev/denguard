package com.denguard.report.dto;

import com.denguard.report.domain.ReportStatus;
import com.denguard.report.domain.StatusHistory;
import java.time.Instant;

/**
 * Mudança de status como vista pelo autor da denúncia: com a observação, sem o agente responsável.
 */
public record StatusHistoryResponse(ReportStatus previousStatus, ReportStatus newStatus, String note,
        Instant createdAt) implements StatusHistoryEntryResponse {

    public static StatusHistoryResponse from(StatusHistory history) {
        return new StatusHistoryResponse(history.getPreviousStatus(), history.getNewStatus(), history.getNote(),
                history.getCreatedAt());
    }
}

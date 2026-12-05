package com.denguard.report.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Uma mudança de status da denúncia (tabela status_history, RF15). Criada só por
 * {@link Report#changeStatus}, na mesma transação da mudança. O {@link #toString()} não expõe a observação.
 */
@Entity
@Table(name = "status_history")
public class StatusHistory {

    @Id
    private UUID id;

    @Column(name = "report_id", nullable = false)
    private UUID reportId;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_status", nullable = false, length = 30)
    private ReportStatus previousStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", nullable = false, length = 30)
    private ReportStatus newStatus;

    /** Agente que fez a mudança; nunca mostrado ao autor. */
    @Column(name = "responsible_id", nullable = false)
    private UUID responsibleId;

    @Column(nullable = false, length = StatusNote.MAX_LENGTH)
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Exigido pelo JPA. */
    protected StatusHistory() {
    }

    static StatusHistory record(UUID reportId, ReportStatus previousStatus, ReportStatus newStatus,
            UUID responsibleId, String note, Instant now) {
        StatusHistory history = new StatusHistory();
        history.id = UUID.randomUUID();
        history.reportId = Objects.requireNonNull(reportId);
        history.previousStatus = Objects.requireNonNull(previousStatus);
        history.newStatus = Objects.requireNonNull(newStatus);
        history.responsibleId = Objects.requireNonNull(responsibleId);
        history.note = Objects.requireNonNull(note);
        history.createdAt = Objects.requireNonNull(now);
        return history;
    }

    public UUID getId() {
        return id;
    }

    public UUID getReportId() {
        return reportId;
    }

    public ReportStatus getPreviousStatus() {
        return previousStatus;
    }

    public ReportStatus getNewStatus() {
        return newStatus;
    }

    public UUID getResponsibleId() {
        return responsibleId;
    }

    public String getNote() {
        return note;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof StatusHistory history && id != null && id.equals(history.id));
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return "StatusHistory[id=" + id + ", reportId=" + reportId + ", " + previousStatus + " -> " + newStatus
                + ", note=***]";
    }
}

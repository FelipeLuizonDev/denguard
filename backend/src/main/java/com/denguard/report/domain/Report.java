package com.denguard.report.domain;

import com.denguard.region.domain.GeoPoint;
import com.denguard.region.domain.Region;
import com.denguard.user.domain.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Denúncia de possível foco do Aedes aegypti (tabela reports). O {@link #toString()} não expõe a descrição
 * (texto livre, pode conter dado pessoal) nem as coordenadas.
 */
@Entity
@Table(name = "reports")
public class Report {

    @Id
    private UUID id;

    /** Identificador exposto no mapa público (T1.09), distinto do {@link #id}. */
    @Column(name = "public_id", nullable = false, unique = true)
    private UUID publicId;

    /** Autor da denúncia (cidadão), sempre vindo do token. */
    @Column(name = "user_id", nullable = false)
    private UUID authorId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "region_id", nullable = false)
    private Region region;

    @Column(nullable = false, length = 1000)
    private String description;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ReportStatus status;

    @Column(name = "photo_key", nullable = false, length = 100)
    private String photoKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Nulo só antes de persistir; o Hibernate grava 0 no insert (bloqueio otimista, ADR 0003). */
    @Version
    @Column(nullable = false)
    private Long version;

    /** Exigido pelo JPA. */
    protected Report() {
    }

    /**
     * Registra uma denúncia nova, com status {@link ReportStatus#REGISTERED} e sem histórico.
     *
     * @throws IllegalArgumentException se a descrição for inválida ou se {@code id} e {@code publicId} coincidirem
     */
    public static Report register(UUID id, UUID publicId, UUID authorId, Region region, String description,
            GeoPoint point, String photoKey, Instant now) {
        if (Objects.equals(id, publicId)) {
            throw new IllegalArgumentException("id e publicId devem ser distintos");
        }
        if (ReportDescription.violation(description).isPresent()) {
            throw new IllegalArgumentException("Descrição inválida");
        }
        Report report = new Report();
        report.id = Objects.requireNonNull(id);
        report.publicId = Objects.requireNonNull(publicId);
        report.authorId = Objects.requireNonNull(authorId);
        report.region = Objects.requireNonNull(region);
        report.description = ReportDescription.normalize(description);
        report.latitude = point.latitude();
        report.longitude = point.longitude();
        report.status = ReportStatus.REGISTERED;
        report.photoKey = Objects.requireNonNull(photoKey);
        report.createdAt = Objects.requireNonNull(now);
        report.updatedAt = now;
        return report;
    }

    /**
     * Quem pode ler a denúncia e a foto (RNF04): o autor, como cidadão, e qualquer agente. Sem hierarquia de
     * papéis: o administrador não herda o acesso do agente (T1.03).
     */
    public boolean isVisibleTo(UUID userId, Role role) {
        return role == Role.AGENT || (role == Role.CITIZEN && authorId.equals(userId));
    }

    /**
     * Muda o status (RF07) e devolve a linha de histórico (RF15), a gravar na mesma transação. A {@code version}
     * é incrementada pelo Hibernate no flush.
     *
     * @throws InvalidStatusTransitionException se o ADR 0003 não permitir a mudança
     * @throws IllegalArgumentException se a observação for inválida
     */
    public StatusHistory changeStatus(ReportStatus target, String note, UUID responsibleId, Instant now) {
        if (StatusNote.violation(note).isPresent()) {
            throw new IllegalArgumentException("Observação inválida");
        }
        Objects.requireNonNull(responsibleId);
        Objects.requireNonNull(now);
        if (!status.canTransitionTo(target)) {
            throw new InvalidStatusTransitionException(status, target);
        }
        StatusHistory history = StatusHistory.record(id, status, target, responsibleId,
                StatusNote.normalize(note), now);
        status = target;
        updatedAt = now;
        return history;
    }

    public UUID getId() {
        return id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public UUID getAuthorId() {
        return authorId;
    }

    public Region getRegion() {
        return region;
    }

    public String getDescription() {
        return description;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public ReportStatus getStatus() {
        return status;
    }

    public String getPhotoKey() {
        return photoKey;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Long getVersion() {
        return version;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof Report report && id != null && id.equals(report.id));
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return "Report[id=" + id + ", status=" + status + ", description=***, location=***]";
    }
}

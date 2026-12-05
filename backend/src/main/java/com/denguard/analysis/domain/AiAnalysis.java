package com.denguard.analysis.domain;

import com.denguard.region.domain.Region;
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
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Job de análise de uma região numa janela (T1.10, RF09). É também o item da fila do worker (ADR 0006).
 * O snapshot e o resultado ficam em JSONB, como texto já serializado pela camada de serviço.
 */
@Entity
@Table(name = "ai_analyses")
public class AiAnalysis {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "region_id", nullable = false)
    private Region region;

    /** Agente que pediu; não sai nas respostas. */
    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Column(name = "window_days", nullable = false)
    private int windowDays;

    @Column(name = "window_start", nullable = false)
    private Instant windowStart;

    @Column(name = "window_end", nullable = false)
    private Instant windowEnd;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AnalysisStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "lease_token")
    private UUID leaseToken;

    @Column(name = "lease_expires_at")
    private Instant leaseExpiresAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "data_snapshot")
    private String dataSnapshot;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result")
    private String result;

    @Column(length = 100)
    private String model;

    @Column(name = "prompt_version", length = 50)
    private String promptVersion;

    @Column(name = "generated_at")
    private Instant generatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "failure_code", length = 40)
    private String failureCode;

    @Column(name = "failure_message", length = 300)
    private String failureMessage;

    @Version
    @Column(nullable = false)
    private Long version;

    /** Exigido pelo JPA. */
    protected AiAnalysis() {
    }

    /**
     * Pedido novo, {@link AnalysisStatus#PENDING}, sem tentativas.
     */
    public static AiAnalysis request(UUID id, Region region, UUID requestedBy, AnalysisWindow window) {
        AiAnalysis analysis = new AiAnalysis();
        analysis.id = Objects.requireNonNull(id, "id");
        analysis.region = Objects.requireNonNull(region, "region");
        analysis.requestedBy = Objects.requireNonNull(requestedBy, "requestedBy");
        analysis.windowDays = window.days();
        analysis.windowStart = window.start();
        analysis.windowEnd = window.end();
        analysis.requestedAt = window.end();
        analysis.status = AnalysisStatus.PENDING;
        return analysis;
    }

    /**
     * Entrega o job a um worker (ADR 0006): {@code RUNNING}, mais uma tentativa e um lease novo.
     *
     * @throws IllegalStateException se o job não estiver pendente nem com o lease vencido
     */
    public void claim(UUID newLeaseToken, Instant now, Duration leaseDuration) {
        boolean expired = status == AnalysisStatus.RUNNING && !now.isBefore(leaseExpiresAt);
        if (status != AnalysisStatus.PENDING && !expired) {
            throw new IllegalStateException("job não disponível para claim");
        }
        status = AnalysisStatus.RUNNING;
        attempts++;
        leaseToken = Objects.requireNonNull(newLeaseToken, "newLeaseToken");
        leaseExpiresAt = now.plus(leaseDuration);
    }

    /** Grava o snapshot só no primeiro claim; os seguintes reaproveitam o mesmo. */
    public void freezeSnapshot(String snapshotJson) {
        if (dataSnapshot == null) {
            dataSnapshot = Objects.requireNonNull(snapshotJson, "snapshotJson");
        }
    }

    /** Indica se o worker que apresenta {@code token} ainda tem o job: {@code RUNNING}, mesmo token, lease em dia. */
    public boolean holdsLease(UUID token, Instant now) {
        return status == AnalysisStatus.RUNNING && token != null && token.equals(leaseToken)
                && now.isBefore(leaseExpiresAt);
    }

    /**
     * Conclui o job com o resultado já validado; {@code generatedAt} e {@code completedAt} são do servidor.
     */
    public void complete(String resultJson, String model, String promptVersion, Instant now) {
        requireRunning();
        status = AnalysisStatus.COMPLETED;
        result = Objects.requireNonNull(resultJson, "resultJson");
        this.model = Objects.requireNonNull(model, "model");
        this.promptVersion = Objects.requireNonNull(promptVersion, "promptVersion");
        generatedAt = now;
        completedAt = now;
        releaseLease();
    }

    /**
     * Registra a falha relatada pelo worker: volta a {@code PENDING} se for {@code retryable} e ainda houver
     * tentativas; senão, encerra como {@code FAILED} com código e mensagem visíveis ao agente.
     */
    public void fail(AnalysisFailureCode code, String message, boolean retryable, int maxAttempts, Instant now) {
        requireRunning();
        releaseLease();
        if (retryable && attempts < maxAttempts) {
            status = AnalysisStatus.PENDING;
            return;
        }
        status = AnalysisStatus.FAILED;
        failureCode = code.name();
        failureMessage = Objects.requireNonNull(message, "message");
        completedAt = now;
    }

    private void requireRunning() {
        if (status != AnalysisStatus.RUNNING) {
            throw new IllegalStateException("job não está em execução");
        }
    }

    private void releaseLease() {
        leaseToken = null;
        leaseExpiresAt = null;
    }

    public AnalysisWindow window() {
        return new AnalysisWindow(windowDays, windowStart, windowEnd);
    }

    public UUID getId() {
        return id;
    }

    public Region getRegion() {
        return region;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }

    public int getWindowDays() {
        return windowDays;
    }

    public Instant getWindowStart() {
        return windowStart;
    }

    public Instant getWindowEnd() {
        return windowEnd;
    }

    public AnalysisStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public UUID getLeaseToken() {
        return leaseToken;
    }

    public Instant getLeaseExpiresAt() {
        return leaseExpiresAt;
    }

    public String getDataSnapshot() {
        return dataSnapshot;
    }

    public String getResult() {
        return result;
    }

    public String getModel() {
        return model;
    }

    public String getPromptVersion() {
        return promptVersion;
    }

    public Instant getGeneratedAt() {
        return generatedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public String getFailureCode() {
        return failureCode;
    }

    public String getFailureMessage() {
        return failureMessage;
    }

    /** Sem o token do lease, o snapshot nem o resultado. */
    @Override
    public String toString() {
        return "AiAnalysis[id=" + id + ", status=" + status + ", attempts=" + attempts + "]";
    }
}

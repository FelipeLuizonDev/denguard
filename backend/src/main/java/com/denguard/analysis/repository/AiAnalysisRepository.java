package com.denguard.analysis.repository;

import com.denguard.analysis.domain.AiAnalysis;
import com.denguard.analysis.domain.AnalysisStatus;
import com.denguard.analysis.domain.ReportFact;
import com.denguard.report.domain.ReportStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Acesso à tabela ai_analyses.
 */
public interface AiAnalysisRepository extends JpaRepository<AiAnalysis, UUID> {

    /** Job com a região carregada na mesma consulta. */
    @EntityGraph(attributePaths = "region")
    Optional<AiAnalysis> findWithRegionById(UUID id);

    /** Job em andamento da mesma região e janela (no máximo um, pelo índice único parcial). */
    @EntityGraph(attributePaths = "region")
    Optional<AiAnalysis> findFirstByRegionIdAndWindowDaysAndStatusIn(UUID regionId, int windowDays,
            Collection<AnalysisStatus> statuses);

    /**
     * Marca como {@code FAILED} ({@code LEASE_EXPIRED}) os jobs com lease vencido que já gastaram as tentativas.
     * Roda no início do claim, na mesma transação.
     */
    @Modifying
    @Query(value = """
            UPDATE ai_analyses
            SET status = 'FAILED', failure_code = 'LEASE_EXPIRED', failure_message = :message, completed_at = :now,
                lease_token = NULL, lease_expires_at = NULL, version = version + 1
            WHERE status = 'RUNNING' AND lease_expires_at <= :now AND attempts >= :maxAttempts
            """, nativeQuery = true)
    int expireExhaustedLeases(Instant now, int maxAttempts, String message);

    /**
     * Próximo job da fila (ADR 0006): o pendente, ou em execução com lease vencido e tentativas sobrando, mais
     * antigo. {@code SKIP LOCKED} faz workers simultâneos pegarem jobs diferentes, nunca o mesmo.
     */
    @Query(value = """
            SELECT * FROM ai_analyses
            WHERE status = 'PENDING'
               OR (status = 'RUNNING' AND lease_expires_at <= :now AND attempts < :maxAttempts)
            ORDER BY requested_at, id
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<AiAnalysis> lockNextClaimable(Instant now, int maxAttempts);

    /**
     * Status e data das denúncias da região que entram no snapshot: criadas antes do fim da janela e, além das da
     * janela anterior em diante, as ainda abertas (para {@code open.now}). Sem texto, autor nem local.
     */
    @Query("""
            SELECT new com.denguard.analysis.domain.ReportFact(r.status, r.createdAt)
            FROM Report r
            WHERE r.region.id = :regionId AND r.createdAt < :end
              AND (r.createdAt >= :previousStart OR r.status IN :openStatuses)
            """)
    List<ReportFact> findReportFacts(UUID regionId, Instant previousStart, Instant end,
            Collection<ReportStatus> openStatuses);
}

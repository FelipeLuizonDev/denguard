package com.denguard.report.repository;

import com.denguard.report.domain.StatusHistory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Acesso à tabela status_history.
 */
public interface StatusHistoryRepository extends JpaRepository<StatusHistory, UUID> {

    /** Histórico de uma denúncia em ordem cronológica; o ID desempata (índice ix_status_history_report). */
    List<StatusHistory> findByReportIdOrderByCreatedAtAscIdAsc(UUID reportId);
}

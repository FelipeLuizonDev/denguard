package com.denguard.report.repository;

import com.denguard.report.domain.Report;
import com.denguard.report.domain.ReportStatus;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/**
 * Acesso à tabela reports.
 */
public interface ReportRepository extends JpaRepository<Report, UUID> {

    /** Denúncia com a região carregada na mesma consulta. */
    @EntityGraph(attributePaths = "region")
    Optional<Report> findWithRegionById(UUID id);

    /** Denúncias de um autor, com a região, na ordem pedida (índice ix_reports_user_created). */
    @EntityGraph(attributePaths = "region")
    Page<Report> findByAuthorId(UUID authorId, Pageable pageable);

    /** Denúncias com um status, com a região (índice ix_reports_status_created). */
    @EntityGraph(attributePaths = "region")
    Page<Report> findByStatus(ReportStatus status, Pageable pageable);

    /** Denúncias em qualquer um dos status, com a região (mapa público). */
    @EntityGraph(attributePaths = "region")
    Page<Report> findByStatusIn(Collection<ReportStatus> statuses, Pageable pageable);

    /** Todas as denúncias, com a região. */
    @EntityGraph(attributePaths = "region")
    @Query("SELECT r FROM Report r")
    Page<Report> findAllWithRegion(Pageable pageable);
}

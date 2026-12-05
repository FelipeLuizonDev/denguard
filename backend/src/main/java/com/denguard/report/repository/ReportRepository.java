package com.denguard.report.repository;

import com.denguard.report.domain.Report;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Acesso à tabela reports.
 */
public interface ReportRepository extends JpaRepository<Report, UUID> {

    /** Denúncia com a região carregada na mesma consulta. */
    @EntityGraph(attributePaths = "region")
    Optional<Report> findWithRegionById(UUID id);
}

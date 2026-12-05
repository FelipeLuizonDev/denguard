package com.denguard.report.repository;

import com.denguard.report.domain.Report;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Acesso à tabela reports.
 */
public interface ReportRepository extends JpaRepository<Report, UUID> {
}

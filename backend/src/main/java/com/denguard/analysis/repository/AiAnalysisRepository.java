package com.denguard.analysis.repository;

import com.denguard.analysis.domain.AiAnalysis;
import com.denguard.analysis.domain.AnalysisStatus;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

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
}

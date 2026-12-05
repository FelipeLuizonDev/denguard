package com.denguard.analysis.service;

import com.denguard.analysis.domain.AiAnalysis;
import com.denguard.analysis.domain.AnalysisStatus;
import com.denguard.analysis.domain.AnalysisWindow;
import com.denguard.analysis.dto.AnalysisResponse;
import com.denguard.analysis.dto.CreateAnalysisRequest;
import com.denguard.analysis.repository.AiAnalysisRepository;
import com.denguard.region.domain.Region;
import com.denguard.region.repository.RegionRepository;
import com.denguard.shared.error.ApiException;
import com.denguard.shared.error.ErrorCode;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Pedido e consulta de análises pelo agente (T1.10, RF09).
 */
@Service
public class AnalysisService {

    private static final Logger log = LoggerFactory.getLogger(AnalysisService.class);

    /** Estados em que um pedido igual devolve o job existente (P5 da T1.10). */
    static final Set<AnalysisStatus> IN_PROGRESS = EnumSet.of(AnalysisStatus.PENDING, AnalysisStatus.RUNNING);

    private final AiAnalysisRepository analysisRepository;
    private final RegionRepository regionRepository;
    private final AnalysisDocuments documents;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public AnalysisService(AiAnalysisRepository analysisRepository, RegionRepository regionRepository,
            AnalysisDocuments documents, Clock clock, PlatformTransactionManager transactionManager) {
        this.analysisRepository = analysisRepository;
        this.regionRepository = regionRepository;
        this.documents = documents;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * Cria o job, ou devolve o que já está em andamento para a mesma região e janela. Sem {@code @Transactional}:
     * se um pedido simultâneo vencer a corrida pelo índice único, a busca do job existente roda numa transação
     * nova, depois da que falhou.
     *
     * @throws ApiException {@code VALIDATION_FAILED} com {@code fields.regionId} e/ou {@code fields.windowDays}
     */
    public AnalysisResponse request(UUID agentId, CreateAnalysisRequest body) {
        Map<String, String> fields = new TreeMap<>();
        Region region = region(body.regionId(), fields);
        int days = body.windowDays() == null ? AnalysisWindow.DEFAULT_DAYS : body.windowDays();
        if (!AnalysisWindow.isAllowed(days)) {
            fields.put("windowDays", "validation.windowDays.invalid");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, fields);
        }
        try {
            return transactionTemplate.execute(status -> inProgress(region.getId(), days)
                    .orElseGet(() -> create(region, agentId, days)));
        } catch (DataIntegrityViolationException e) {
            return transactionTemplate.execute(status -> inProgress(region.getId(), days).orElseThrow(() -> e));
        }
    }

    /**
     * @throws ApiException {@code ANALYSIS_NOT_FOUND}
     */
    @Transactional(readOnly = true)
    public AnalysisResponse find(UUID id) {
        return analysisRepository.findWithRegionById(id)
                .map(documents::response)
                .orElseThrow(() -> new ApiException(ErrorCode.ANALYSIS_NOT_FOUND));
    }

    private Optional<AnalysisResponse> inProgress(UUID regionId, int days) {
        return analysisRepository.findFirstByRegionIdAndWindowDaysAndStatusIn(regionId, days, IN_PROGRESS)
                .map(documents::response);
    }

    private AnalysisResponse create(Region region, UUID agentId, int days) {
        AnalysisWindow window = AnalysisWindow.endingAt(clock.instant().truncatedTo(ChronoUnit.MICROS), days);
        AiAnalysis analysis = analysisRepository.saveAndFlush(
                AiAnalysis.request(UUID.randomUUID(), region, agentId, window));
        log.info("Análise pedida: id={}, região={}, janela={}d, agente={}", analysis.getId(), region.getId(), days,
                agentId);
        return documents.response(analysis);
    }

    private Region region(String value, Map<String, String> fields) {
        if (value == null || value.isBlank()) {
            fields.put("regionId", "validation.required");
            return null;
        }
        UUID id;
        try {
            id = UUID.fromString(value.strip());
        } catch (IllegalArgumentException e) {
            fields.put("regionId", "validation.regionId.invalid");
            return null;
        }
        Optional<Region> region = regionRepository.findById(id);
        if (region.isEmpty()) {
            fields.put("regionId", "validation.regionId.notFound");
        }
        return region.orElse(null);
    }
}

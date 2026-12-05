package com.denguard.analysis.service;

import com.denguard.analysis.domain.AiAnalysis;
import com.denguard.analysis.domain.AnalysisTool;
import com.denguard.analysis.domain.RegionIndicators;
import com.denguard.analysis.domain.ReportFact;
import com.denguard.analysis.dto.AnalysisClaimResponse;
import com.denguard.analysis.dto.AnalysisRegionResponse;
import com.denguard.analysis.dto.AnalysisToolResponse;
import com.denguard.analysis.dto.IndicatorResponse;
import com.denguard.analysis.repository.AiAnalysisRepository;
import com.denguard.config.DenguardProperties;
import com.denguard.report.domain.ReportStatus;
import com.denguard.shared.error.ApiException;
import com.denguard.shared.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lado do worker de IA na fila de análises (T1.10, ADR 0006): claim, ferramentas sobre o snapshot congelado,
 * resultado e falha.
 */
@Service
public class WorkerAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(WorkerAnalysisService.class);

    /** Mensagem do job que gastou as tentativas sem o worker concluir dentro do lease. */
    static final String LEASE_EXPIRED_MESSAGE = "O worker não concluiu a análise dentro do prazo, em todas as tentativas.";

    private static final List<ReportStatus> OPEN = Arrays.stream(ReportStatus.values())
            .filter(status -> !status.isFinal())
            .toList();

    private final AiAnalysisRepository analysisRepository;
    private final AnalysisDocuments documents;
    private final DenguardProperties.Analysis settings;
    private final Clock clock;

    public WorkerAnalysisService(AiAnalysisRepository analysisRepository, AnalysisDocuments documents,
            DenguardProperties properties, Clock clock) {
        this.analysisRepository = analysisRepository;
        this.documents = documents;
        this.settings = properties.analysis();
        this.clock = clock;
    }

    /**
     * Entrega o próximo job ao worker, ou nada se a fila estiver vazia. Antes, encerra como {@code FAILED} os jobs
     * cujo lease venceu na última tentativa.
     */
    @Transactional
    public Optional<AnalysisClaimResponse> claim() {
        Instant now = now();
        int expired = analysisRepository.expireExhaustedLeases(now, settings.maxAttempts(), LEASE_EXPIRED_MESSAGE);
        if (expired > 0) {
            log.warn("Análises encerradas por lease vencido nas tentativas: {}", expired);
        }
        return analysisRepository.lockNextClaimable(now, settings.maxAttempts()).map(analysis -> {
            analysis.claim(UUID.randomUUID(), now, settings.leaseDuration());
            if (analysis.getDataSnapshot() == null) {
                analysis.freezeSnapshot(documents.write(documents.snapshot(analysis, indicators(analysis))));
            }
            log.info("Análise entregue ao worker: id={}, região={}, tentativa={}", analysis.getId(),
                    analysis.getRegion().getId(), analysis.getAttempts());
            return new AnalysisClaimResponse(analysis.getId(), analysis.getLeaseToken(),
                    analysis.getLeaseExpiresAt(), analysis.getAttempts(),
                    AnalysisRegionResponse.from(analysis.getRegion()), analysis.getWindowDays(),
                    analysis.getWindowStart(), analysis.getWindowEnd());
        });
    }

    /**
     * Fatia do snapshot pedida por uma ferramenta.
     *
     * @throws ApiException {@code ANALYSIS_NOT_FOUND} ou {@code ANALYSIS_LEASE_CONFLICT}
     */
    @Transactional(readOnly = true)
    public AnalysisToolResponse tool(UUID id, String leaseToken, AnalysisTool tool) {
        AiAnalysis analysis = leased(id, leaseToken);
        AnalysisDocuments.Snapshot snapshot = documents.snapshot(analysis);
        return new AnalysisToolResponse(snapshot.region(), snapshot.window(),
                tool.select(snapshot.domainIndicators()).stream()
                        .map(indicator -> new IndicatorResponse(indicator.id(), indicator.value()))
                        .toList());
    }

    /**
     * Job que o worker ainda tem: existe, está {@code RUNNING}, o token é o atual e o lease não venceu.
     */
    AiAnalysis leased(UUID id, String leaseToken) {
        AiAnalysis analysis = analysisRepository.findWithRegionById(id)
                .orElseThrow(() -> new ApiException(ErrorCode.ANALYSIS_NOT_FOUND));
        if (!analysis.holdsLease(parseToken(leaseToken), now())) {
            throw new ApiException(ErrorCode.ANALYSIS_LEASE_CONFLICT);
        }
        return analysis;
    }

    private RegionIndicators indicators(AiAnalysis analysis) {
        List<ReportFact> facts = analysisRepository.findReportFacts(analysis.getRegion().getId(),
                analysis.window().previousStart(), analysis.getWindowEnd(), OPEN);
        return RegionIndicators.compute(analysis.window(), facts);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    /** Token ausente ou que não é UUID nunca é o atual. */
    private static UUID parseToken(String value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value.strip());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

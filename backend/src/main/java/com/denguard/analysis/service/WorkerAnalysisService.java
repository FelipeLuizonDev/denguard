package com.denguard.analysis.service;

import com.denguard.analysis.domain.AiAnalysis;
import com.denguard.analysis.domain.AnalysisFailureCode;
import com.denguard.analysis.domain.AnalysisResultDraft;
import com.denguard.analysis.domain.AnalysisResultValidator;
import com.denguard.analysis.domain.AnalysisTool;
import com.denguard.analysis.domain.AttentionLevel;
import com.denguard.analysis.domain.EvidenceDraft;
import com.denguard.analysis.domain.RegionIndicators;
import com.denguard.analysis.domain.ReportFact;
import com.denguard.analysis.dto.AnalysisClaimResponse;
import com.denguard.analysis.dto.AnalysisFailureRequest;
import com.denguard.analysis.dto.AnalysisResponse;
import com.denguard.analysis.dto.AnalysisResultRequest;
import com.denguard.analysis.dto.EvidenceResponse;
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
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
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

    private static final int MAX_FAILURE_MESSAGE = 300;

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
     * Conclui o job com o resultado do worker, depois de validá-lo contra o snapshot. Com erro de validação, nada é
     * gravado e o job continua {@code RUNNING}.
     *
     * @throws ApiException {@code ANALYSIS_NOT_FOUND}, {@code ANALYSIS_LEASE_CONFLICT} ou {@code VALIDATION_FAILED}
     */
    @Transactional
    public AnalysisResponse complete(UUID id, String leaseToken, AnalysisResultRequest body) {
        AiAnalysis analysis = leased(id, leaseToken);
        AnalysisResultDraft draft = draft(body);
        Map<String, BigDecimal> snapshot = new LinkedHashMap<>();
        documents.snapshot(analysis).domainIndicators().forEach(item -> snapshot.put(item.id(), item.value()));
        Map<String, String> violations = AnalysisResultValidator.violations(draft, snapshot, settings.minReports());
        if (!violations.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, violations);
        }
        AttentionLevel level = AttentionLevel.valueOf(draft.level());
        AnalysisDocuments.Result result = new AnalysisDocuments.Result(level, draft.justification().strip(),
                draft.evidence().stream()
                        .map(item -> new EvidenceResponse(item.indicator().strip(), item.value(), item.sourceId()))
                        .toList(),
                strip(draft.limitations()), strip(draft.recommendations()));
        analysis.complete(documents.write(result), draft.model().strip(), draft.promptVersion().strip(), now());
        log.info("Análise concluída: id={}, região={}, nível={}, tentativa={}", analysis.getId(),
                analysis.getRegion().getId(), level, analysis.getAttempts());
        return documents.response(analysis);
    }

    /**
     * Registra a falha relatada pelo worker: volta à fila se for {@code retryable} e houver tentativas; senão,
     * {@code FAILED}.
     *
     * @throws ApiException {@code ANALYSIS_NOT_FOUND}, {@code ANALYSIS_LEASE_CONFLICT} ou {@code VALIDATION_FAILED}
     */
    @Transactional
    public AnalysisResponse fail(UUID id, String leaseToken, AnalysisFailureRequest body) {
        AiAnalysis analysis = leased(id, leaseToken);
        Map<String, String> violations = new TreeMap<>();
        AnalysisFailureCode code = failureCode(body.code(), violations);
        failureMessage(body.message(), violations);
        if (body.retryable() == null) {
            violations.put("retryable", "validation.required");
        }
        if (!violations.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, violations);
        }
        analysis.fail(code, body.message().strip(), body.retryable(), settings.maxAttempts(), now());
        log.warn("Análise com falha relatada: id={}, região={}, código={}, status={}, tentativa={}",
                analysis.getId(), analysis.getRegion().getId(), code, analysis.getStatus(), analysis.getAttempts());
        return documents.response(analysis);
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

    private static AnalysisResultDraft draft(AnalysisResultRequest body) {
        List<EvidenceDraft> evidence = body.evidence() == null ? null : body.evidence().stream()
                .map(item -> item == null ? null : new EvidenceDraft(item.indicator(), item.value(), item.sourceId()))
                .toList();
        return new AnalysisResultDraft(body.level(), body.justification(), evidence, body.limitations(),
                body.recommendations(), body.model(), body.promptVersion(), body.unknownFields());
    }

    private static List<String> strip(List<String> items) {
        return items == null ? List.of() : items.stream().map(String::strip).toList();
    }

    private static AnalysisFailureCode failureCode(String value, Map<String, String> violations) {
        if (value == null || value.isBlank()) {
            violations.put("code", "validation.required");
            return null;
        }
        AnalysisFailureCode code = Arrays.stream(AnalysisFailureCode.values())
                .filter(AnalysisFailureCode::reportableByWorker)
                .filter(candidate -> candidate.name().equals(value.strip()))
                .findFirst()
                .orElse(null);
        if (code == null) {
            violations.put("code", "validation.failureCode.invalid");
        }
        return code;
    }

    private static void failureMessage(String value, Map<String, String> violations) {
        String stripped = value == null ? "" : value.strip();
        if (stripped.isEmpty()) {
            violations.put("message", "validation.required");
        } else if (stripped.codePointCount(0, stripped.length()) > MAX_FAILURE_MESSAGE) {
            violations.put("message", "validation.failureMessage.size");
        } else if (stripped.codePoints().anyMatch(Character::isISOControl)) {
            violations.put("message", "validation.text.invalidCharacters");
        }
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

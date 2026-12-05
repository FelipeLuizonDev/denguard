package com.denguard.report.service;

import com.denguard.report.domain.InvalidStatusTransitionException;
import com.denguard.report.domain.Report;
import com.denguard.report.domain.ReportStatus;
import com.denguard.report.domain.StatusHistory;
import com.denguard.report.domain.StatusNote;
import com.denguard.report.dto.AgentReportResponse;
import com.denguard.report.dto.AgentStatusHistoryResponse;
import com.denguard.report.dto.ChangeStatusRequest;
import com.denguard.report.dto.StatusHistoryEntryResponse;
import com.denguard.report.dto.StatusHistoryResponse;
import com.denguard.report.repository.ReportRepository;
import com.denguard.report.repository.StatusHistoryRepository;
import com.denguard.shared.error.ApiException;
import com.denguard.shared.error.ErrorCode;
import com.denguard.shared.security.AuthenticatedUser;
import com.denguard.shared.web.PageQuery;
import com.denguard.shared.web.PageResponse;
import com.denguard.user.domain.Role;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Atendimento da denúncia pelo agente (RF07) e histórico de status (RF15).
 *
 * <p>Mudança de status, nesta ordem: campos (todos juntos), existência, {@code version} e transição (ADR 0003).
 * Status, {@code updated_at}, {@code version} e a linha de histórico são gravados na mesma transação. Se outra
 * mudança confirmar antes (mesma {@code version}), o {@code @Version} do Hibernate faz esta falhar, e o
 * tratamento global responde {@code VERSION_CONFLICT}.
 */
@Service
public class ReportHandlingService {

    private static final Logger log = LoggerFactory.getLogger(ReportHandlingService.class);

    /** Fila de atendimento: mais antigas primeiro; o ID desempata, para a ordem não mudar entre páginas. */
    private static final Sort OLDEST_FIRST = Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));

    private final ReportAccessService reportAccess;
    private final ReportRepository reportRepository;
    private final StatusHistoryRepository historyRepository;
    private final Clock clock;

    public ReportHandlingService(ReportAccessService reportAccess, ReportRepository reportRepository,
            StatusHistoryRepository historyRepository, Clock clock) {
        this.reportAccess = reportAccess;
        this.reportRepository = reportRepository;
        this.historyRepository = historyRepository;
        this.clock = clock;
    }

    /**
     * Muda o status da denúncia e grava o histórico.
     *
     * @param agentId agente autenticado (do token), gravado como responsável
     * @throws ApiException {@code VALIDATION_FAILED}, {@code REPORT_NOT_FOUND}, {@code VERSION_CONFLICT} ou
     *         {@code INVALID_STATUS_TRANSITION}
     */
    @Transactional
    public AgentReportResponse changeStatus(UUID reportId, UUID agentId, ChangeStatusRequest request) {
        ReportStatus target = validate(request);
        Report report = reportAccess.load(reportId);
        if (!request.version().equals(report.getVersion())) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }
        ReportStatus previous = report.getStatus();
        StatusHistory history;
        try {
            history = report.changeStatus(target, request.note(), agentId, Instant.now(clock));
        } catch (InvalidStatusTransitionException e) {
            throw new ApiException(ErrorCode.INVALID_STATUS_TRANSITION);
        }
        historyRepository.save(history);
        // Flush aqui para a resposta já trazer a version nova; um conflito no flush vira VERSION_CONFLICT.
        reportRepository.saveAndFlush(report);
        log.info("Status da denúncia alterado: id={}, {} -> {}, agente={}", reportId, previous, target, agentId);
        return AgentReportResponse.from(report);
    }

    /**
     * Lista de trabalho do agente (RF07): todas as denúncias, inclusive finais, ou só as de um status.
     *
     * @param status nome exato do status, ou {@code null} para todas
     * @throws ApiException {@code VALIDATION_FAILED} com {@code fields.status}, {@code fields.page} e/ou
     *         {@code fields.size}, todos juntos
     */
    @Transactional(readOnly = true)
    public PageResponse<AgentReportResponse> list(String status, String page, String size) {
        Map<String, String> fields = new TreeMap<>(PageQuery.violations(page, size));
        Optional<ReportStatus> filter = parseStatus(status);
        if (status != null && filter.isEmpty()) {
            fields.put("status", "validation.status.invalid");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, fields);
        }
        PageQuery query = PageQuery.parse(page, size);
        Pageable pageable = PageRequest.of(query.page(), query.size(), OLDEST_FIRST);
        return PageResponse.from(filter
                .map(value -> reportRepository.findByStatus(value, pageable))
                .orElseGet(() -> reportRepository.findAllWithRegion(pageable)), AgentReportResponse::from);
    }

    /** Detalhe na visão do agente, com a {@code version}. */
    @Transactional(readOnly = true)
    public AgentReportResponse findForAgent(UUID reportId) {
        return AgentReportResponse.from(reportAccess.load(reportId));
    }

    /**
     * Histórico em ordem cronológica, na visão de quem pede: o agente vê o responsável; o autor, não.
     *
     * @throws ApiException {@code REPORT_NOT_FOUND} ou {@code ACCESS_DENIED}
     */
    @Transactional(readOnly = true)
    public List<StatusHistoryEntryResponse> history(UUID reportId, AuthenticatedUser user) {
        reportAccess.loadVisible(reportId, user);
        List<StatusHistory> entries = historyRepository.findByReportIdOrderByCreatedAtAscIdAsc(reportId);
        return entries.stream()
                .map(entry -> user.role() == Role.AGENT
                        ? (StatusHistoryEntryResponse) AgentStatusHistoryResponse.from(entry)
                        : StatusHistoryResponse.from(entry))
                .toList();
    }

    /** Todos os erros de campo juntos; devolve o status pedido. */
    private static ReportStatus validate(ChangeStatusRequest request) {
        Map<String, String> fields = new TreeMap<>();
        Optional<ReportStatus> target = parseStatus(request.status());
        if (request.status() == null || request.status().isBlank()) {
            fields.put("status", "validation.required");
        } else if (target.isEmpty()) {
            fields.put("status", "validation.status.invalid");
        }
        StatusNote.violation(request.note()).ifPresent(key -> fields.put("note", key));
        if (request.version() == null) {
            fields.put("version", "validation.required");
        } else if (request.version() < 0) {
            fields.put("version", "validation.version.invalid");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, fields);
        }
        return target.orElseThrow();
    }

    /** Status pelo nome exato do enum, ou vazio se ausente ou desconhecido. */
    static Optional<ReportStatus> parseStatus(String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(ReportStatus.valueOf(value));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}

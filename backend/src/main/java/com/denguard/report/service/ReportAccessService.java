package com.denguard.report.service;

import com.denguard.report.domain.Report;
import com.denguard.report.repository.ReportRepository;
import com.denguard.shared.error.ApiException;
import com.denguard.shared.error.ErrorCode;
import com.denguard.shared.security.AuthenticatedUser;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Carrega a denúncia conferindo existência e dono (RNF04), para os services de leitura (T1.07) e de
 * atendimento (T1.08). Ordem: existência (404) antes do dono (403).
 */
@Service
public class ReportAccessService {

    private static final Logger log = LoggerFactory.getLogger(ReportAccessService.class);

    private final ReportRepository reportRepository;

    public ReportAccessService(ReportRepository reportRepository) {
        this.reportRepository = reportRepository;
    }

    /**
     * Denúncia, com a região, visível ao usuário: o autor ou um agente.
     *
     * @throws ApiException {@code REPORT_NOT_FOUND} ou {@code ACCESS_DENIED}
     */
    @Transactional(readOnly = true)
    public Report loadVisible(UUID reportId, AuthenticatedUser user) {
        Report report = load(reportId);
        if (!report.isVisibleTo(user.id(), user.role())) {
            log.warn("Acesso negado à denúncia: id={}, usuário={}", reportId, user.id());
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        return report;
    }

    /**
     * Denúncia, com a região, sem conferir o dono (uso do agente, cujo papel já foi conferido na rota).
     *
     * @throws ApiException {@code REPORT_NOT_FOUND}
     */
    @Transactional(readOnly = true)
    public Report load(UUID reportId) {
        return reportRepository.findWithRegionById(reportId)
                .orElseThrow(() -> new ApiException(ErrorCode.REPORT_NOT_FOUND));
    }
}

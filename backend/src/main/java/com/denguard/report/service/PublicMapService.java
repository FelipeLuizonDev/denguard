package com.denguard.report.service;

import com.denguard.report.domain.ReportStatus;
import com.denguard.report.dto.PublicMapPointResponse;
import com.denguard.report.repository.ReportRepository;
import com.denguard.shared.web.PageQuery;
import com.denguard.shared.web.PageResponse;
import java.util.Arrays;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mapa público (RF04): denúncias não finalizadas, das mais recentes para as mais antigas.
 */
@Service
public class PublicMapService {

    /** Página padrão e máxima de 100 pontos (P2 da T1.09). */
    public static final PageQuery.Limits LIMITS = new PageQuery.Limits(100, 100, "validation.size.range100");

    /** Status mostrados no mapa: os não finalizados (P1 da T1.09). */
    private static final List<ReportStatus> OPEN = Arrays.stream(ReportStatus.values())
            .filter(status -> !status.isFinal())
            .toList();

    /** O desempate pelo id deixa a paginação estável; nenhum dos dois campos sai na resposta. */
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final ReportRepository reportRepository;

    public PublicMapService(ReportRepository reportRepository) {
        this.reportRepository = reportRepository;
    }

    /**
     * @throws com.denguard.shared.error.ApiException {@code VALIDATION_FAILED} com {@code fields.page} e/ou
     *         {@code fields.size}
     */
    @Transactional(readOnly = true)
    public PageResponse<PublicMapPointResponse> points(String page, String size) {
        PageQuery query = PageQuery.parse(page, size, LIMITS);
        return PageResponse.from(reportRepository.findByStatusIn(OPEN,
                PageRequest.of(query.page(), query.size(), NEWEST_FIRST)), PublicMapPointResponse::from);
    }
}

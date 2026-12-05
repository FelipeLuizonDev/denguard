package com.denguard.report.service;

import com.denguard.photo.domain.PhotoFormat;
import com.denguard.photo.service.PhotoService;
import com.denguard.region.domain.GeoPoint;
import com.denguard.region.domain.Region;
import com.denguard.region.service.RegionService;
import com.denguard.report.domain.Report;
import com.denguard.report.domain.ReportDescription;
import com.denguard.report.dto.CreateReportRequest;
import com.denguard.report.dto.ReportPhotoResponse;
import com.denguard.report.dto.ReportResponse;
import com.denguard.report.repository.ReportRepository;
import com.denguard.shared.error.ApiException;
import com.denguard.shared.error.ErrorCode;
import com.denguard.shared.security.AuthenticatedUser;
import com.denguard.shared.web.PageQuery;
import com.denguard.shared.web.PageResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Registro (RF03) e leitura (RF08) de denúncia.
 *
 * <p>Registro: confere do mais barato para o mais caro, para não gravar foto de pedido
 * inválido: campos e presença da foto, região, foto, e só então a denúncia.
 *
 * <p>A foto é gravada antes da transação da denúncia. Se a gravação da denúncia falhar, inclusive no commit,
 * a foto é apagada. Por isso a transação é aberta aqui com {@link TransactionTemplate}, e não com
 * {@code @Transactional}: a limpeza precisa ver também a falha do commit.
 */
@Service
public class ReportService {

    private static final Logger log = LoggerFactory.getLogger(ReportService.class);

    /** Mais recentes primeiro; o ID desempata, para a ordem não mudar entre páginas. */
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final ReportRepository reportRepository;
    private final RegionService regionService;
    private final PhotoService photoService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public ReportService(ReportRepository reportRepository, RegionService regionService, PhotoService photoService,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.reportRepository = reportRepository;
        this.regionService = regionService;
        this.photoService = photoService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * @param authorId cidadão autenticado (do token, nunca do corpo)
     * @param photo bytes da foto, ou {@code null} se a parte não veio
     * @throws ApiException {@code VALIDATION_FAILED}, {@code OUTSIDE_SERVICE_AREA}, {@code INVALID_PHOTO} ou
     *         {@code PHOTO_TOO_LARGE}
     */
    public ReportResponse register(UUID authorId, CreateReportRequest data, byte[] photo) {
        Map<String, String> fields = new TreeMap<>();
        ReportDescription.violation(data.description()).ifPresent(key -> fields.put("description", key));
        fields.putAll(GeoPoint.violations(data.latitude(), data.longitude()));
        if (photo == null) {
            fields.put("photo", "validation.photo.required");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, fields);
        }

        GeoPoint point = new GeoPoint(data.latitude(), data.longitude());
        Region region = regionService.locate(point);
        String photoKey = photoService.store(photo);

        Report report;
        try {
            report = transactionTemplate.execute(status -> reportRepository.save(Report.register(
                    UUID.randomUUID(), UUID.randomUUID(), authorId, region, data.description(), point, photoKey,
                    Instant.now(clock))));
        } catch (RuntimeException e) {
            removeOrphanPhoto(photoKey, e);
            throw e;
        }
        log.info("Denúncia registrada: id={}, região={}, foto={}", report.getId(), region.getName(), photoKey);
        return ReportResponse.from(report);
    }

    /** Denúncias do próprio cidadão (RF08); o autor vem do token, nunca de parâmetro. */
    @Transactional(readOnly = true)
    public PageResponse<ReportResponse> listMine(UUID authorId, PageQuery query) {
        return PageResponse.from(reportRepository.findByAuthorId(authorId,
                PageRequest.of(query.page(), query.size(), NEWEST_FIRST)), ReportResponse::from);
    }

    /**
     * Denúncia visível ao usuário: o autor ou um agente (RNF04).
     *
     * @throws ApiException {@code REPORT_NOT_FOUND} ou {@code ACCESS_DENIED}
     */
    @Transactional(readOnly = true)
    public ReportResponse findVisible(UUID reportId, AuthenticatedUser user) {
        return ReportResponse.from(loadVisible(reportId, user));
    }

    /**
     * Foto da denúncia visível ao usuário. A chave vem do banco, nunca do cliente.
     *
     * @throws ApiException {@code REPORT_NOT_FOUND} ou {@code ACCESS_DENIED}
     */
    @Transactional(readOnly = true)
    public ReportPhotoResponse loadPhoto(UUID reportId, AuthenticatedUser user) {
        Report report = loadVisible(reportId, user);
        String key = report.getPhotoKey();
        byte[] content = photoService.load(key).orElseThrow(() -> {
            // Inconsistência do servidor (P3 da T1.07): vira 500, com o que for preciso para investigar.
            log.error("Foto da denúncia ausente no disco: id={}, foto={}", reportId, key);
            return new IllegalStateException("Foto da denúncia ausente no disco");
        });
        return new ReportPhotoResponse(content, PhotoFormat.ofKey(key).mediaType());
    }

    /** Ordem: existência (404) antes do dono (403). */
    private Report loadVisible(UUID reportId, AuthenticatedUser user) {
        Report report = reportRepository.findWithRegionById(reportId)
                .orElseThrow(() -> new ApiException(ErrorCode.REPORT_NOT_FOUND));
        if (!report.isVisibleTo(user.id(), user.role())) {
            log.warn("Acesso negado à denúncia: id={}, usuário={}", reportId, user.id());
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        return report;
    }

    private void removeOrphanPhoto(String photoKey, RuntimeException cause) {
        try {
            photoService.delete(photoKey);
            log.warn("Falha ao gravar a denúncia; foto {} removida", photoKey);
        } catch (RuntimeException cleanupFailure) {
            cause.addSuppressed(cleanupFailure);
            log.error("Falha ao gravar a denúncia e ao remover a foto {}; arquivo órfão", photoKey, cleanupFailure);
        }
    }
}

package com.denguard.report.controller;

import com.denguard.report.dto.CreateReportRequest;
import com.denguard.report.dto.ReportPhotoResponse;
import com.denguard.report.dto.ReportResponse;
import com.denguard.report.service.ReportService;
import com.denguard.shared.security.AuthenticatedUser;
import com.denguard.shared.web.PageQuery;
import com.denguard.shared.web.PageResponse;
import java.io.IOException;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Rotas de denúncia: registro pelo cidadão (RF03) e leitura pelo autor ou pelo agente (RF08).
 */
@RestController
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    /**
     * Registra uma denúncia (RF03): parte {@code data} em JSON e parte {@code photo} com a imagem.
     * A foto ausente vira erro de campo, junto dos demais, em vez do 400 genérico do Spring.
     */
    @PostMapping(path = "/api/reports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('CITIZEN')")
    public ResponseEntity<ReportResponse> register(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestPart("data") CreateReportRequest data,
            @RequestPart(name = "photo", required = false) MultipartFile photo) throws IOException {
        byte[] content = isAbsent(photo) ? null : photo.getBytes();
        ReportResponse response = reportService.register(user.id(), data, content);
        URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}").buildAndExpand(response.id()).toUri();
        return ResponseEntity.created(location).body(response);
    }

    /** Denúncias do próprio cidadão (RF08), paginadas, mais recentes primeiro. */
    @GetMapping("/api/reports/mine")
    @PreAuthorize("hasRole('CITIZEN')")
    public PageResponse<ReportResponse> mine(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size) {
        return reportService.listMine(user.id(), PageQuery.parse(page, size));
    }

    /** Detalhe da denúncia (RF08): o autor ou um agente; dono conferido no service (RNF04). */
    @GetMapping("/api/reports/{id}")
    @PreAuthorize("hasAnyRole('CITIZEN', 'AGENT')")
    public ReportResponse detail(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return reportService.findVisible(id, user);
    }

    /**
     * Foto da denúncia, já sem metadados. Sem nome de arquivo nem chave na resposta, e sem cache compartilhado.
     */
    @GetMapping("/api/reports/{id}/photo")
    @PreAuthorize("hasAnyRole('CITIZEN', 'AGENT')")
    public ResponseEntity<byte[]> photo(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        ReportPhotoResponse photo = reportService.loadPhoto(id, user);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(photo.mediaType()))
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(photo.content());
    }

    /** Parte ausente, ou vazia e sem nome de arquivo (campo de arquivo do formulário não preenchido). */
    private static boolean isAbsent(MultipartFile photo) {
        return photo == null
                || (photo.isEmpty() && (photo.getOriginalFilename() == null || photo.getOriginalFilename().isBlank()));
    }
}

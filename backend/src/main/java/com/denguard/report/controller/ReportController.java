package com.denguard.report.controller;

import com.denguard.report.dto.CreateReportRequest;
import com.denguard.report.dto.ReportResponse;
import com.denguard.report.service.ReportService;
import com.denguard.shared.security.AuthenticatedUser;
import java.io.IOException;
import java.net.URI;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Rotas de denúncia do cidadão.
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

    /** Parte ausente, ou vazia e sem nome de arquivo (campo de arquivo do formulário não preenchido). */
    private static boolean isAbsent(MultipartFile photo) {
        return photo == null
                || (photo.isEmpty() && (photo.getOriginalFilename() == null || photo.getOriginalFilename().isBlank()));
    }
}

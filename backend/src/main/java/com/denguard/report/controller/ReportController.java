package com.denguard.report.controller;

import com.denguard.report.dto.AgentReportResponse;
import com.denguard.report.dto.ChangeStatusRequest;
import com.denguard.report.dto.CreateReportRequest;
import com.denguard.report.dto.ReportPhotoResponse;
import com.denguard.report.dto.ReportResponse;
import com.denguard.report.dto.StatusHistoryEntryResponse;
import com.denguard.report.service.ReportHandlingService;
import com.denguard.report.service.ReportService;
import com.denguard.shared.security.AuthenticatedUser;
import com.denguard.shared.web.PageQuery;
import com.denguard.shared.web.PageResponse;
import com.denguard.user.domain.Role;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Rotas de denúncia: registro pelo cidadão (RF03), leitura pelo autor ou pelo agente (RF08), mudança de status
 * pelo agente (RF07) e histórico (RF15).
 */
@RestController
public class ReportController {

    private final ReportService reportService;
    private final ReportHandlingService handlingService;

    public ReportController(ReportService reportService, ReportHandlingService handlingService) {
        this.reportService = reportService;
        this.handlingService = handlingService;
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

    /**
     * Detalhe da denúncia (RF08): o autor ou um agente; dono conferido no service (RNF04). O agente recebe a
     * {@code version}, que devolve no PATCH de status; o autor, não.
     */
    @GetMapping("/api/reports/{id}")
    @PreAuthorize("hasAnyRole('CITIZEN', 'AGENT')")
    public Object detail(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return user.role() == Role.AGENT ? handlingService.findForAgent(id) : reportService.findVisible(id, user);
    }

    /** Muda o status (RF07): só o agente, com observação e a {@code version} que viu (ADR 0003). */
    @PatchMapping(path = "/api/reports/{id}/status", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('AGENT')")
    public AgentReportResponse changeStatus(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @RequestBody ChangeStatusRequest request) {
        return handlingService.changeStatus(id, user.id(), request);
    }

    /** Histórico de status (RF15), em ordem cronológica: o autor ou um agente; só o agente vê o responsável. */
    @GetMapping("/api/reports/{id}/history")
    @PreAuthorize("hasAnyRole('CITIZEN', 'AGENT')")
    public List<StatusHistoryEntryResponse> history(@AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID id) {
        return handlingService.history(id, user);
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

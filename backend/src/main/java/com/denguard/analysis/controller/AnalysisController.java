package com.denguard.analysis.controller;

import com.denguard.analysis.dto.AnalysisResponse;
import com.denguard.analysis.dto.CreateAnalysisRequest;
import com.denguard.analysis.service.AnalysisService;
import com.denguard.shared.security.AuthenticatedUser;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Análise de região pela IA, na visão do agente (RF09). O processamento é assíncrono: o pedido devolve 202 com
 * o job, e o agente consulta o andamento pelo {@code GET}.
 */
@RestController
public class AnalysisController {

    private final AnalysisService analysisService;

    public AnalysisController(AnalysisService analysisService) {
        this.analysisService = analysisService;
    }

    @PostMapping(path = "/api/analyses", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('AGENT')")
    public ResponseEntity<AnalysisResponse> request(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestBody CreateAnalysisRequest body) {
        AnalysisResponse response = analysisService.request(user.id(), body);
        return ResponseEntity.accepted().location(URI.create("/api/analyses/" + response.id())).body(response);
    }

    @GetMapping("/api/analyses/{id}")
    @PreAuthorize("hasRole('AGENT')")
    public AnalysisResponse find(@PathVariable UUID id) {
        return analysisService.find(id);
    }
}

package com.denguard.analysis.controller;

import com.denguard.analysis.domain.AnalysisTool;
import com.denguard.analysis.dto.AnalysisClaimResponse;
import com.denguard.analysis.dto.AnalysisFailureRequest;
import com.denguard.analysis.dto.AnalysisResponse;
import com.denguard.analysis.dto.AnalysisResultRequest;
import com.denguard.analysis.dto.AnalysisToolResponse;
import com.denguard.analysis.service.WorkerAnalysisService;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * API interna do worker de IA (ADR 0006). A cadeia de segurança de {@code /api/internal/**} exige a chave do
 * worker; as rotas sobre um job exigem também o token do lease atual em {@value #LEASE_HEADER}.
 */
@RestController
public class InternalAnalysisController {

    static final String LEASE_HEADER = "X-Lease-Token";

    private final WorkerAnalysisService workerService;

    public InternalAnalysisController(WorkerAnalysisService workerService) {
        this.workerService = workerService;
    }

    /** Pega o próximo job da fila; 204 quando não há job. */
    @PostMapping("/api/internal/analyses/claim")
    public ResponseEntity<AnalysisClaimResponse> claim() {
        return workerService.claim()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** Ferramenta {@code get_region_summary}. */
    @GetMapping("/api/internal/analyses/{id}/tools/region-summary")
    public AnalysisToolResponse regionSummary(@PathVariable UUID id,
            @RequestHeader(name = LEASE_HEADER, required = false) String leaseToken) {
        return workerService.tool(id, leaseToken, AnalysisTool.REGION_SUMMARY);
    }

    /** Ferramenta {@code compare_periods}. */
    @GetMapping("/api/internal/analyses/{id}/tools/compare-periods")
    public AnalysisToolResponse comparePeriods(@PathVariable UUID id,
            @RequestHeader(name = LEASE_HEADER, required = false) String leaseToken) {
        return workerService.tool(id, leaseToken, AnalysisTool.COMPARE_PERIODS);
    }

    /** Ferramenta {@code get_indicators}. */
    @GetMapping("/api/internal/analyses/{id}/tools/indicators")
    public AnalysisToolResponse indicators(@PathVariable UUID id,
            @RequestHeader(name = LEASE_HEADER, required = false) String leaseToken) {
        return workerService.tool(id, leaseToken, AnalysisTool.INDICATORS);
    }

    /** Entrega o resultado; 400 com todos os campos inválidos, e o job segue {@code RUNNING}. */
    @PostMapping("/api/internal/analyses/{id}/result")
    public AnalysisResponse result(@PathVariable UUID id,
            @RequestHeader(name = LEASE_HEADER, required = false) String leaseToken,
            @RequestBody AnalysisResultRequest body) {
        return workerService.complete(id, leaseToken, body);
    }

    /** Relata a falha; o job volta à fila ou termina {@code FAILED}. */
    @PostMapping("/api/internal/analyses/{id}/failure")
    public AnalysisResponse failure(@PathVariable UUID id,
            @RequestHeader(name = LEASE_HEADER, required = false) String leaseToken,
            @RequestBody AnalysisFailureRequest body) {
        return workerService.fail(id, leaseToken, body);
    }
}

package com.denguard.report.controller;

import com.denguard.report.dto.AgentReportResponse;
import com.denguard.report.service.ReportHandlingService;
import com.denguard.shared.web.PageQuery;
import com.denguard.shared.web.PageResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Rotas do agente de saúde. O prefixo {@code /api/agent/**} já exige o papel {@code AGENT} (T1.03).
 */
@RestController
public class AgentReportController {

    private final ReportHandlingService handlingService;

    public AgentReportController(ReportHandlingService handlingService) {
        this.handlingService = handlingService;
    }

    /** Lista de trabalho (RF07): das mais antigas para as mais novas, com filtro opcional por um status. */
    @GetMapping("/api/agent/reports")
    public PageResponse<AgentReportResponse> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size) {
        return handlingService.list(status, page, size);
    }
}

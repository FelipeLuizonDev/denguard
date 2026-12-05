package com.denguard.analysis.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * API interna do worker de IA (ADR 0006). A cadeia de segurança de {@code /api/internal/**} exige a chave do
 * worker.
 */
@RestController
public class InternalAnalysisController {

    /** Pega o próximo job da fila; 204 quando não há job. */
    @PostMapping("/api/internal/analyses/claim")
    public ResponseEntity<Object> claim() {
        return ResponseEntity.noContent().build();
    }
}

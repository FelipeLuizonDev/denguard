package com.denguard.analysis.dto;

/**
 * Motivo da falha do job, visível ao agente (RNF14).
 */
public record AnalysisFailureResponse(String code, String message) {
}

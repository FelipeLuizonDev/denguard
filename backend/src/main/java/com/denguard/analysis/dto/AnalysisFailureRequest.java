package com.denguard.analysis.dto;

/**
 * Falha relatada pelo worker. Os campos chegam como texto e {@code Boolean} para virarem erros de campo, todos
 * juntos, em vez de corpo malformado.
 */
public record AnalysisFailureRequest(String code, String message, Boolean retryable) {
}

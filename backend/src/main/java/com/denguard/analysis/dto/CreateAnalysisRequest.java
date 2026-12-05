package com.denguard.analysis.dto;

/**
 * Pedido de análise pelo agente. {@code regionId} chega como texto para um valor que não é UUID virar erro de
 * campo junto dos demais; {@code windowDays} ausente vale 30.
 */
public record CreateAnalysisRequest(String regionId, Integer windowDays) {
}

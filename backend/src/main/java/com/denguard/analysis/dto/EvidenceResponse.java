package com.denguard.analysis.dto;

import java.math.BigDecimal;

/**
 * Evidência do resultado, com o indicador do snapshot que a sustenta.
 */
public record EvidenceResponse(String indicator, BigDecimal value, String sourceId) {
}

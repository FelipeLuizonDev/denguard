package com.denguard.analysis.dto;

import java.math.BigDecimal;

/**
 * Evidência enviada pelo worker; o {@code sourceId} e o {@code value} são conferidos com o snapshot.
 */
public record EvidenceRequest(String indicator, BigDecimal value, String sourceId) {
}

package com.denguard.analysis.domain;

import java.math.BigDecimal;

/**
 * Evidência como chega do worker, ainda não validada: rótulo, valor e o indicador do snapshot citado.
 */
public record EvidenceDraft(String indicator, BigDecimal value, String sourceId) {
}

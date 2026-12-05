package com.denguard.analysis.dto;

import java.math.BigDecimal;

/**
 * Indicador agregado do snapshot.
 */
public record IndicatorResponse(String id, BigDecimal value) {
}

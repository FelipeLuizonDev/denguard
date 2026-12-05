package com.denguard.analysis.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Indicador agregado do snapshot, citado pela evidência do resultado ({@code sourceId}).
 */
public record Indicator(String id, BigDecimal value) {

    public Indicator {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(value, "value");
    }
}

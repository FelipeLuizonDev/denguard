package com.denguard.analysis.domain;

/**
 * Nível de atenção estimado (RF09). Classificação experimental baseada em denúncias, não previsão epidemiológica.
 */
public enum AttentionLevel {
    LOW,
    MODERATE,
    HIGH,
    /** Dados insuficientes: ausência de denúncia não prova ausência de risco. */
    INSUFFICIENT
}

package com.denguard.prevention.domain;

/**
 * Tipo do artigo de prevenção. Artigo de saúde precisa de fonte oficial; artigo sobre a plataforma pode citar
 * a própria equipe (T1.13, P6).
 */
public enum PreventionCategory {
    HEALTH,
    PLATFORM
}

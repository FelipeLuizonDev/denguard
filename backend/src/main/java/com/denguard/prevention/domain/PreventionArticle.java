package com.denguard.prevention.domain;

import java.util.List;

/**
 * Artigo de prevenção do pacote de conteúdo (RF12). Listas nulas viram vazias, para o validador apontar o
 * problema em vez de falhar.
 */
public record PreventionArticle(String slug, PreventionCategory category, String title, String summary,
        List<PreventionSection> sections, List<PreventionSource> sources, String reviewedAt) {

    public PreventionArticle {
        sections = sections == null ? List.of() : List.copyOf(sections);
        sources = sources == null ? List.of() : List.copyOf(sources);
    }
}

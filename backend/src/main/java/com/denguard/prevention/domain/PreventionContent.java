package com.denguard.prevention.domain;

import java.util.List;
import java.util.Optional;

/**
 * Pacote de conteúdo de prevenção numa versão (por exemplo, {@code 2026-12-v1}), com os artigos na ordem de
 * exibição.
 */
public record PreventionContent(String contentVersion, List<PreventionArticle> articles) {

    public PreventionContent {
        articles = articles == null ? List.of() : List.copyOf(articles);
    }

    /** Artigo pelo {@code slug}, se existir. */
    public Optional<PreventionArticle> find(String slug) {
        return articles.stream().filter(article -> article.slug().equals(slug)).findFirst();
    }
}

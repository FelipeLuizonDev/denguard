package com.denguard.prevention.dto;

import com.denguard.prevention.domain.PreventionArticle;

/**
 * Item da lista de prevenção: o suficiente para mostrar o cartão do artigo.
 */
public record PreventionArticleSummary(String slug, String title, String summary, String reviewedAt) {

    public static PreventionArticleSummary from(PreventionArticle article) {
        return new PreventionArticleSummary(article.slug(), article.title(), article.summary(),
                article.reviewedAt());
    }
}

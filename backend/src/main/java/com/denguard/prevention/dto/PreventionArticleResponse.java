package com.denguard.prevention.dto;

import com.denguard.prevention.domain.PreventionArticle;
import java.util.List;

/**
 * Artigo de prevenção completo, em texto puro. A categoria interna do pacote não é exposta.
 */
public record PreventionArticleResponse(String contentVersion, String slug, String title, String summary,
        List<PreventionSectionResponse> sections, List<PreventionSourceResponse> sources, String reviewedAt) {

    public static PreventionArticleResponse from(String contentVersion, PreventionArticle article) {
        return new PreventionArticleResponse(contentVersion, article.slug(), article.title(), article.summary(),
                article.sections().stream().map(PreventionSectionResponse::from).toList(),
                article.sources().stream().map(PreventionSourceResponse::from).toList(),
                article.reviewedAt());
    }
}

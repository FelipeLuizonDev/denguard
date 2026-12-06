package com.denguard.prevention.dto;

import com.denguard.prevention.domain.PreventionContent;
import java.util.List;

/**
 * Lista pública dos artigos de prevenção, na ordem do pacote. Leve: sem corpo nem fontes.
 */
public record PreventionListResponse(String contentVersion, List<PreventionArticleSummary> articles) {

    public static PreventionListResponse from(PreventionContent content) {
        return new PreventionListResponse(content.contentVersion(),
                content.articles().stream().map(PreventionArticleSummary::from).toList());
    }
}

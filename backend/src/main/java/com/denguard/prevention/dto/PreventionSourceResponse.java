package com.denguard.prevention.dto;

import com.denguard.prevention.domain.PreventionSource;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Fonte de um artigo. Sem {@code url} quando a fonte é a própria equipe do projeto.
 */
public record PreventionSourceResponse(String title, String publisher,
        @JsonInclude(JsonInclude.Include.NON_NULL) String url, String accessedAt) {

    public static PreventionSourceResponse from(PreventionSource source) {
        return new PreventionSourceResponse(source.title(), source.publisher(), source.url(), source.accessedAt());
    }
}

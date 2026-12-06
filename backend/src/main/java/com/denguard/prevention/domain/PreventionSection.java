package com.denguard.prevention.domain;

import java.util.List;

/**
 * Seção de um artigo: título, parágrafos e itens em texto puro, sem HTML nem Markdown (T1.13, P2).
 */
public record PreventionSection(String heading, List<String> paragraphs, List<String> items) {

    public PreventionSection {
        paragraphs = paragraphs == null ? List.of() : List.copyOf(paragraphs);
        items = items == null ? List.of() : List.copyOf(items);
    }
}

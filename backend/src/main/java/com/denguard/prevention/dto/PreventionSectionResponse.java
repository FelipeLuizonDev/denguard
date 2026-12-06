package com.denguard.prevention.dto;

import com.denguard.prevention.domain.PreventionSection;
import java.util.List;

/**
 * Seção de um artigo: título, parágrafos e itens de lista, sempre presentes (vazios quando não há).
 */
public record PreventionSectionResponse(String heading, List<String> paragraphs, List<String> items) {

    public static PreventionSectionResponse from(PreventionSection section) {
        return new PreventionSectionResponse(section.heading(), section.paragraphs(), section.items());
    }
}

package com.denguard.analysis.domain;

import java.util.List;
import java.util.Set;

/**
 * Ferramentas que o agente de IA pode chamar (RF09). Não têm argumentos: a região e a janela são as do job, então
 * o modelo não escolhe outra região nem monta consulta. Cada uma devolve uma fatia dos indicadores do snapshot.
 */
public enum AnalysisTool {

    /** {@code get_region_summary}: totais da janela por status e denúncias abertas. */
    REGION_SUMMARY(Set.of("current.total", "current.registered", "current.underReview", "current.inProgress",
            "current.resolved", "current.dismissed", "open.now", "open.oldestDays")),

    /** {@code compare_periods}: janela atual contra a anterior. */
    COMPARE_PERIODS(Set.of("current.total", "previous.total", "change.absolute", "change.percent")),

    /** {@code get_indicators}: todos os indicadores. */
    INDICATORS(null);

    private final Set<String> ids;

    AnalysisTool(Set<String> ids) {
        this.ids = ids;
    }

    /** Indicadores da ferramenta, na ordem do snapshot. */
    public List<Indicator> select(List<Indicator> indicators) {
        return ids == null ? List.copyOf(indicators)
                : indicators.stream().filter(indicator -> ids.contains(indicator.id())).toList();
    }
}

package com.denguard.analysis.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Valida o resultado entregue pelo worker e confere cada evidência com o snapshot (T1.10, regras 6 e 7).
 * Devolve todos os erros juntos (campo → chave da mensagem); vazio se o resultado for válido.
 */
public final class AnalysisResultValidator {

    static final int MAX_JUSTIFICATION = 2000;
    static final int MAX_EVIDENCE = 10;
    static final int MAX_INDICATOR_LABEL = 100;
    static final int MAX_LIMITATIONS = 5;
    static final int MAX_RECOMMENDATIONS = 5;
    static final int MAX_ITEM = 300;
    static final int MAX_MODEL = 100;
    static final int MAX_PROMPT_VERSION = 50;

    /** Indicador que mede a quantidade de dados da janela, base da regra de dados insuficientes. */
    static final String TOTAL_INDICATOR = "current.total";

    private AnalysisResultValidator() {
    }

    /**
     * @param snapshot indicadores do snapshot do job, por {@code id}
     * @param minReports mínimo de denúncias na janela para aceitar um nível diferente de {@code INSUFFICIENT}
     */
    public static Map<String, String> violations(AnalysisResultDraft draft, Map<String, BigDecimal> snapshot,
            int minReports) {
        Map<String, String> fields = new TreeMap<>();
        AttentionLevel level = level(draft.level(), fields);
        text(fields, "justification", draft.justification(), MAX_JUSTIFICATION, "validation.justification.size",
                true);

        List<EvidenceDraft> evidence = draft.evidence() == null ? List.of() : draft.evidence();
        int minEvidence = level == AttentionLevel.INSUFFICIENT ? 0 : 1;
        if (evidence.size() < minEvidence || evidence.size() > MAX_EVIDENCE) {
            fields.put("evidence", "validation.evidence.size");
        }
        for (int i = 0; i < evidence.size(); i++) {
            evidence(fields, "evidence[" + i + "]", evidence.get(i), snapshot);
        }

        list(fields, "limitations", draft.limitations(), 1, MAX_LIMITATIONS, "validation.limitations.size");
        list(fields, "recommendations", draft.recommendations(), 0, MAX_RECOMMENDATIONS,
                "validation.recommendations.size");
        text(fields, "model", draft.model(), MAX_MODEL, "validation.model.size", false);
        text(fields, "promptVersion", draft.promptVersion(), MAX_PROMPT_VERSION, "validation.promptVersion.size",
                false);
        if (draft.unknownFields() != null) {
            draft.unknownFields().keySet().forEach(name -> fields.put(name, "validation.field.unknown"));
        }

        BigDecimal total = snapshot.getOrDefault(TOTAL_INDICATOR, BigDecimal.ZERO);
        if (level != null && level != AttentionLevel.INSUFFICIENT
                && total.compareTo(BigDecimal.valueOf(minReports)) < 0) {
            fields.put("level", "validation.level.insufficientData");
        }
        return fields;
    }

    private static AttentionLevel level(String value, Map<String, String> fields) {
        if (value == null || value.isBlank()) {
            fields.put("level", "validation.required");
            return null;
        }
        try {
            return AttentionLevel.valueOf(value);
        } catch (IllegalArgumentException e) {
            fields.put("level", "validation.level.invalid");
            return null;
        }
    }

    private static void evidence(Map<String, String> fields, String prefix, EvidenceDraft item,
            Map<String, BigDecimal> snapshot) {
        if (item == null) {
            fields.put(prefix, "validation.required");
            return;
        }
        text(fields, prefix + ".indicator", item.indicator(), MAX_INDICATOR_LABEL, "validation.indicator.size",
                false);
        BigDecimal expected = null;
        if (item.sourceId() == null || item.sourceId().isBlank()) {
            fields.put(prefix + ".sourceId", "validation.required");
        } else if (!snapshot.containsKey(item.sourceId())) {
            fields.put(prefix + ".sourceId", "validation.evidence.unknownSource");
        } else {
            expected = snapshot.get(item.sourceId());
        }
        if (item.value() == null) {
            fields.put(prefix + ".value", "validation.required");
        } else if (expected != null && item.value().compareTo(expected) != 0) {
            fields.put(prefix + ".value", "validation.evidence.valueMismatch");
        }
    }

    private static void list(Map<String, String> fields, String name, List<String> items, int min, int max,
            String sizeKey) {
        List<String> values = items == null ? List.of() : items;
        if (values.size() < min || values.size() > max) {
            fields.put(name, sizeKey);
        }
        for (int i = 0; i < values.size(); i++) {
            text(fields, name + "[" + i + "]", values.get(i), MAX_ITEM, "validation.item.size", false);
        }
    }

    /**
     * Texto obrigatório, de 1 ao máximo de caracteres (contando code points, sem os espaços das pontas) e sem
     * caracteres de controle; quebras de linha só onde {@code multiline}.
     */
    private static void text(Map<String, String> fields, String name, String value, int max, String sizeKey,
            boolean multiline) {
        String stripped = value == null ? "" : value.strip();
        if (stripped.isEmpty()) {
            fields.put(name, "validation.required");
        } else if (stripped.codePointCount(0, stripped.length()) > max) {
            fields.put(name, sizeKey);
        } else if (stripped.codePoints().anyMatch(c -> Character.isISOControl(c)
                && !(multiline && (c == '\n' || c == '\r' || c == '\t')))) {
            fields.put(name, "validation.text.invalidCharacters");
        }
    }
}

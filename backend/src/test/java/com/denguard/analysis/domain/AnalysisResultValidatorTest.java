package com.denguard.analysis.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Validação do resultado entregue pelo worker, conferido com o snapshot (T1.10, SCN-RF09-13 e 14).
 */
class AnalysisResultValidatorTest {

    private static final Map<String, BigDecimal> SNAPSHOT = Map.of(
            "current.total", new BigDecimal("12"),
            "change.percent", new BigDecimal("50.0"),
            "current.pendingShare", new BigDecimal("0.75"));
    private static final int MIN_REPORTS = 3;

    @Test
    void scn_rf09_13_validResultHasNoViolations() {
        assertThat(validate(valid())).isEmpty();
    }

    @Test
    void scn_rf09_13_valuesAreComparedNumericallyIgnoringScale() {
        AnalysisResultDraft draft = withEvidence(List.of(
                new EvidenceDraft("Denúncias na janela", new BigDecimal("12.0"), "current.total"),
                new EvidenceDraft("Variação", new BigDecimal("50"), "change.percent")));

        assertThat(validate(draft)).isEmpty();
    }

    @Test
    void scn_rf09_13_allViolationsAreReportedTogether() {
        AnalysisResultDraft draft = new AnalysisResultDraft(
                "CRITICAL",
                "  ",
                List.of(new EvidenceDraft("", new BigDecimal("13"), "current.total"),
                        new EvidenceDraft("Inventado", BigDecimal.ONE, "current.invented"),
                        new EvidenceDraft("Sem valor", null, null)),
                List.of(),
                Collections.nCopies(6, "Recomendação"),
                "",
                "v".repeat(51),
                Map.of("confidence", 0.93));

        assertThat(validate(draft)).containsOnlyKeys(
                "level", "justification", "evidence[0].indicator", "evidence[0].value", "evidence[1].sourceId",
                "evidence[2].value", "evidence[2].sourceId", "limitations", "recommendations", "model",
                "promptVersion", "confidence")
                .containsEntry("level", "validation.level.invalid")
                .containsEntry("justification", "validation.required")
                .containsEntry("evidence[0].value", "validation.evidence.valueMismatch")
                .containsEntry("evidence[1].sourceId", "validation.evidence.unknownSource")
                .containsEntry("confidence", "validation.field.unknown");
    }

    @Test
    void scn_rf09_13_sizesAndCharactersAreChecked() {
        List<String> longItems = List.of("x".repeat(301));
        AnalysisResultDraft draft = new AnalysisResultDraft("LOW", "j".repeat(2001), List.of(), longItems,
                longItems, "m".repeat(101), "v1\u0007", Map.of());

        assertThat(validate(draft))
                .containsEntry("justification", "validation.justification.size")
                .containsEntry("evidence", "validation.evidence.size")
                .containsEntry("limitations[0]", "validation.item.size")
                .containsEntry("recommendations[0]", "validation.item.size")
                .containsEntry("model", "validation.model.size")
                .containsEntry("promptVersion", "validation.text.invalidCharacters");
    }

    @Test
    void scn_rf09_13_limitsAreInclusive() {
        List<EvidenceDraft> ten = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ten.add(new EvidenceDraft("Denúncias", new BigDecimal("12"), "current.total"));
        }
        AnalysisResultDraft draft = new AnalysisResultDraft("HIGH", "j".repeat(2000) + "\n", ten,
                Collections.nCopies(5, "l".repeat(300)), Collections.nCopies(5, "r".repeat(300)),
                "m".repeat(100), "v".repeat(50), Map.of());

        assertThat(validate(draft)).isEmpty();
        assertThat(validate(withEvidence(Collections.nCopies(11,
                new EvidenceDraft("Denúncias", new BigDecimal("12"), "current.total")))))
                .containsEntry("evidence", "validation.evidence.size");
    }

    @Test
    void scn_rf09_14_insufficientDataOnlyAcceptsInsufficientLevel() {
        Map<String, BigDecimal> fewReports = Map.of("current.total", new BigDecimal("2"));
        AnalysisResultDraft high = new AnalysisResultDraft("HIGH", "Muitas denúncias.",
                List.of(new EvidenceDraft("Denúncias", new BigDecimal("2"), "current.total")),
                List.of("Poucos dados."), List.of(), "qwen3:4b", "v1", Map.of());
        AnalysisResultDraft insufficient = new AnalysisResultDraft("INSUFFICIENT", "Dados insuficientes.",
                List.of(), List.of("Ausência de denúncia não prova ausência de risco."), List.of(), "qwen3:4b", "v1",
                Map.of());

        assertThat(AnalysisResultValidator.violations(high, fewReports, MIN_REPORTS))
                .containsEntry("level", "validation.level.insufficientData");
        assertThat(AnalysisResultValidator.violations(insufficient, fewReports, MIN_REPORTS)).isEmpty();
        assertThat(validate(insufficient)).isEmpty();
    }

    private static Map<String, String> validate(AnalysisResultDraft draft) {
        return AnalysisResultValidator.violations(draft, SNAPSHOT, MIN_REPORTS);
    }

    private static AnalysisResultDraft valid() {
        return withEvidence(List.of(new EvidenceDraft("Denúncias na janela", new BigDecimal("12"), "current.total")));
    }

    private static AnalysisResultDraft withEvidence(List<EvidenceDraft> evidence) {
        return new AnalysisResultDraft("MODERATE", "Doze denúncias na janela, 75% ainda pendentes.", evidence,
                List.of("Baseado só em denúncias registradas."), List.of("Priorizar vistorias."), "qwen3:4b", "v1",
                Map.of());
    }
}

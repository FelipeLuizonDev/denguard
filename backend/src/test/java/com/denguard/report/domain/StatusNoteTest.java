package com.denguard.report.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Regras da observação da mudança de status (T1.08), sem Spring.
 */
class StatusNoteTest {

    @Test
    void scn_rf07_4_noteRequiredAndSizeCountedInCodePoints() {
        assertThat(StatusNote.violation(null)).contains("validation.required");
        assertThat(StatusNote.violation(" \n\t ")).contains("validation.required");
        assertThat(StatusNote.violation("a")).isEmpty();
        assertThat(StatusNote.violation("a".repeat(500))).isEmpty();
        assertThat(StatusNote.violation("a".repeat(501))).contains("validation.note.size");
        assertThat(StatusNote.violation("  " + "a".repeat(500) + "  ")).isEmpty();
        assertThat(StatusNote.violation("🦟".repeat(500))).isEmpty();
        assertThat(StatusNote.violation("🦟".repeat(501))).contains("validation.note.size");
    }

    @Test
    void scn_rf07_4_controlCharactersRejectedExceptLineBreaksAndTabs() {
        assertThat(StatusNote.violation("Vistoria\nagendada\r\npara\tquinta")).isEmpty();
        assertThat(StatusNote.violation("Vistoria\u0007 agendada")).contains("validation.note.invalidCharacters");
        assertThat(StatusNote.violation("Vistoria\u0000 agendada")).contains("validation.note.invalidCharacters");
    }

    @Test
    void scn_rf07_4_noteIsStrippedBeforeStoring() {
        assertThat(StatusNote.normalize("  Vistoria agendada \n")).isEqualTo("Vistoria agendada");
    }
}

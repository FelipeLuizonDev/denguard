package com.denguard.report.domain;

import java.util.Optional;

/**
 * Regras da observação da mudança de status (RF07): sem espaços nas pontas, de 1 a 500 caracteres contados como
 * o PostgreSQL conta (pontos de código; coluna {@code VARCHAR(500)}) e sem caracteres de controle, exceto quebra
 * de linha e tabulação. A observação é lida pelo autor da denúncia.
 */
public final class StatusNote {

    public static final int MAX_LENGTH = 500;

    private StatusNote() {
    }

    /** Remove os espaços (inclusive quebras de linha) das pontas. */
    public static String normalize(String raw) {
        return raw == null ? null : raw.strip();
    }

    /** Chave da mensagem do primeiro problema encontrado, ou vazio se a observação é válida. */
    public static Optional<String> violation(String raw) {
        String value = normalize(raw);
        if (value == null || value.isEmpty()) {
            return Optional.of("validation.required");
        }
        if (value.codePointCount(0, value.length()) > MAX_LENGTH) {
            return Optional.of("validation.note.size");
        }
        if (value.codePoints().anyMatch(StatusNote::isForbidden)) {
            return Optional.of("validation.note.invalidCharacters");
        }
        return Optional.empty();
    }

    private static boolean isForbidden(int codePoint) {
        return Character.isISOControl(codePoint) && codePoint != '\n' && codePoint != '\r' && codePoint != '\t';
    }
}

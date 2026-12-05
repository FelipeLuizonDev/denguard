package com.denguard.report.domain;

import java.util.Optional;

/**
 * Regras da descrição da denúncia (RF03): sem espaços nas pontas, de 10 a 1000 caracteres contados como
 * o PostgreSQL conta (pontos de código; coluna {@code VARCHAR(1000)}) e sem caracteres de controle,
 * exceto quebra de linha e tabulação.
 */
public final class ReportDescription {

    public static final int MIN_LENGTH = 10;
    public static final int MAX_LENGTH = 1000;

    private ReportDescription() {
    }

    /** Remove os espaços (inclusive quebras de linha) das pontas. */
    public static String normalize(String raw) {
        return raw == null ? null : raw.strip();
    }

    /** Chave da mensagem do primeiro problema encontrado, ou vazio se a descrição é válida. */
    public static Optional<String> violation(String raw) {
        String value = normalize(raw);
        if (value == null || value.isEmpty()) {
            return Optional.of("validation.required");
        }
        int length = value.codePointCount(0, value.length());
        if (length < MIN_LENGTH || length > MAX_LENGTH) {
            return Optional.of("validation.description.size");
        }
        if (value.codePoints().anyMatch(ReportDescription::isForbidden)) {
            return Optional.of("validation.description.invalidCharacters");
        }
        return Optional.empty();
    }

    private static boolean isForbidden(int codePoint) {
        return Character.isISOControl(codePoint) && codePoint != '\n' && codePoint != '\r' && codePoint != '\t';
    }
}

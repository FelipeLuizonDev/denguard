package com.denguard.shared.web;

import com.denguard.shared.error.ApiException;
import com.denguard.shared.error.ErrorCode;
import java.util.Map;
import java.util.TreeMap;

/**
 * Parâmetros de paginação das listas: {@code page} a partir de 0 e {@code size} de 1 ao máximo da rota
 * ({@link Limits}). Recebe o texto da query para que valores não numéricos também virem erro de campo, junto dos
 * demais. Valores fora da faixa são recusados, nunca ajustados em silêncio.
 */
public record PageQuery(int page, int size) {

    /** Limites das listas comuns: padrão 20, máximo 50. */
    public static final Limits LIST = new Limits(20, 50, "validation.size.range");

    /**
     * Tamanho padrão e máximo de página de uma rota, com a chave da mensagem que cita a faixa.
     */
    public record Limits(int defaultSize, int maxSize, String sizeMessageKey) {

        public Limits {
            if (defaultSize < 1 || defaultSize > maxSize) {
                throw new IllegalArgumentException("tamanho padrão deve estar entre 1 e o máximo");
            }
        }
    }

    /** Paginação com os limites das listas comuns ({@link #LIST}). */
    public static PageQuery parse(String page, String size) {
        return parse(page, size, LIST);
    }

    /**
     * @param page texto do parâmetro, ou {@code null} se ausente (vale 0)
     * @param size texto do parâmetro, ou {@code null} se ausente (vale o padrão da rota)
     * @throws ApiException {@code VALIDATION_FAILED} com {@code fields.page} e/ou {@code fields.size}
     */
    public static PageQuery parse(String page, String size, Limits limits) {
        Map<String, String> fields = violations(page, size, limits);
        if (!fields.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, fields);
        }
        return new PageQuery(parse(page, 0), parse(size, limits.defaultSize()));
    }

    /** Erros de paginação com os limites das listas comuns ({@link #LIST}). */
    public static Map<String, String> violations(String page, String size) {
        return violations(page, size, LIST);
    }

    /**
     * Erros de campo da paginação (campo → chave da mensagem), para juntar com os de outros parâmetros da mesma
     * rota num único {@code VALIDATION_FAILED}. Vazio se os dois forem válidos.
     */
    public static Map<String, String> violations(String page, String size, Limits limits) {
        Map<String, String> fields = new TreeMap<>();
        Integer parsedPage = parse(page, 0);
        Integer parsedSize = parse(size, limits.defaultSize());
        if (parsedPage == null || parsedPage < 0) {
            fields.put("page", "validation.page.min");
        }
        if (parsedSize == null || parsedSize < 1 || parsedSize > limits.maxSize()) {
            fields.put("size", limits.sizeMessageKey());
        }
        return fields;
    }

    /** Número inteiro do texto, o padrão se ausente, ou {@code null} se não for número. */
    private static Integer parse(String value, int defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        try {
            return Integer.valueOf(value.strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}

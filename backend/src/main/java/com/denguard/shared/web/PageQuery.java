package com.denguard.shared.web;

import com.denguard.shared.error.ApiException;
import com.denguard.shared.error.ErrorCode;
import java.util.Map;
import java.util.TreeMap;

/**
 * Parâmetros de paginação das listas ({@code page} a partir de 0, {@code size} de 1 a 50, padrão 20).
 * Recebe o texto da query para que valores não numéricos também virem erro de campo, junto dos demais.
 * Valores fora da faixa são recusados, nunca ajustados em silêncio.
 */
public record PageQuery(int page, int size) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 50;

    /**
     * @param page texto do parâmetro, ou {@code null} se ausente (vale 0)
     * @param size texto do parâmetro, ou {@code null} se ausente (vale {@value #DEFAULT_SIZE})
     * @throws ApiException {@code VALIDATION_FAILED} com {@code fields.page} e/ou {@code fields.size}
     */
    public static PageQuery parse(String page, String size) {
        Map<String, String> fields = violations(page, size);
        if (!fields.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, fields);
        }
        return new PageQuery(parse(page, 0), parse(size, DEFAULT_SIZE));
    }

    /**
     * Erros de campo da paginação (campo → chave da mensagem), para juntar com os de outros parâmetros da mesma
     * rota num único {@code VALIDATION_FAILED}. Vazio se os dois forem válidos.
     */
    public static Map<String, String> violations(String page, String size) {
        Map<String, String> fields = new TreeMap<>();
        Integer parsedPage = parse(page, 0);
        Integer parsedSize = parse(size, DEFAULT_SIZE);
        if (parsedPage == null || parsedPage < 0) {
            fields.put("page", "validation.page.min");
        }
        if (parsedSize == null || parsedSize < 1 || parsedSize > MAX_SIZE) {
            fields.put("size", "validation.size.range");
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

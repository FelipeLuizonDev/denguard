package com.denguard.report.dto;

/**
 * Parte {@code data} do registro de denúncia. Campos opcionais aqui de propósito: a validação junta todos os
 * erros num único {@code VALIDATION_FAILED}. Campos desconhecidos (como {@code userId}) são ignorados: o autor
 * vem sempre do token.
 */
public record CreateReportRequest(String description, Double latitude, Double longitude) {

    /** A descrição é texto livre e pode conter dado pessoal; não vai para logs. */
    @Override
    public String toString() {
        return "CreateReportRequest[description=***, latitude=***, longitude=***]";
    }
}

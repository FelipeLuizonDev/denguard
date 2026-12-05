package com.denguard.report.dto;

/**
 * Corpo do {@code PATCH /api/reports/{id}/status}. Campos opcionais e {@code status} como texto de propósito:
 * a validação junta todos os erros, inclusive status fora do enum, num único {@code VALIDATION_FAILED}.
 *
 * @param version versão da denúncia que o agente viu; diferente da atual → {@code VERSION_CONFLICT}
 */
public record ChangeStatusRequest(String status, String note, Long version) {

    /** A observação é texto livre e pode conter dado pessoal; não vai para logs. */
    @Override
    public String toString() {
        return "ChangeStatusRequest[status=" + status + ", note=***, version=" + version + "]";
    }
}

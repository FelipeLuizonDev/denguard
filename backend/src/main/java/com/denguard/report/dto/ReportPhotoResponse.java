package com.denguard.report.dto;

/**
 * Foto de uma denúncia pronta para a resposta: conteúdo já sem metadados (T1.05) e tipo de mídia.
 */
public record ReportPhotoResponse(byte[] content, String mediaType) {

    /** Não imprime os bytes da foto. */
    @Override
    public String toString() {
        return "ReportPhotoResponse[mediaType=" + mediaType + ", bytes=" + content.length + "]";
    }
}

package com.denguard.prevention.domain;

/**
 * Fonte de um artigo. {@code url} pode faltar só em artigo sobre a plataforma; as datas ficam como texto
 * (AAAA-MM-DD) para o validador apontar o formato errado em vez de falhar na leitura.
 */
public record PreventionSource(String title, String publisher, String url, String accessedAt) {
}

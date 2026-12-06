package com.denguard.shared.error;

import org.springframework.http.HttpStatus;

/**
 * Códigos de erro da API (nomes do glossário). Cada código tem status HTTP fixo e
 * mensagem em português em {@code messages.properties}, na chave {@link #messageKey()}.
 * Códigos de domínio entram aqui junto com a tarefa da regra que os usa.
 */
public enum ErrorCode {

    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),
    ACCESS_DENIED(HttpStatus.FORBIDDEN),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    EMAIL_ALREADY_REGISTERED(HttpStatus.CONFLICT),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
    TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS),
    OUTSIDE_SERVICE_AREA(HttpStatus.BAD_REQUEST),
    INVALID_PHOTO(HttpStatus.BAD_REQUEST),
    PHOTO_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE),
    REPORT_NOT_FOUND(HttpStatus.NOT_FOUND),
    ANALYSIS_NOT_FOUND(HttpStatus.NOT_FOUND),
    PREVENTION_ARTICLE_NOT_FOUND(HttpStatus.NOT_FOUND),
    ANALYSIS_LEASE_CONFLICT(HttpStatus.CONFLICT),
    INVALID_STATUS_TRANSITION(HttpStatus.CONFLICT),
    VERSION_CONFLICT(HttpStatus.CONFLICT),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    public String messageKey() {
        return "error." + name();
    }
}

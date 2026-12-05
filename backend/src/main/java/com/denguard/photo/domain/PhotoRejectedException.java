package com.denguard.photo.domain;

/**
 * Foto recusada pela validação. A mensagem é só para log e nunca traz o conteúdo nem o nome do arquivo.
 */
public class PhotoRejectedException extends RuntimeException {

    /** Motivo da recusa. */
    public enum Reason {
        /** Não é JPEG/PNG válido, está corrompida ou passa do limite de dimensões. */
        INVALID,
        /** Passa do limite de tamanho em bytes. */
        TOO_LARGE
    }

    private final Reason reason;

    public PhotoRejectedException(Reason reason, String detail) {
        super(detail);
        this.reason = reason;
    }

    public PhotoRejectedException(Reason reason, String detail, Throwable cause) {
        super(detail, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}

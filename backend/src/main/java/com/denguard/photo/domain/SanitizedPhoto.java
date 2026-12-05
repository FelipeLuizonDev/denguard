package com.denguard.photo.domain;

import java.util.Objects;

/**
 * Foto aprovada e regravada sem metadados: é o que se guarda, nunca os bytes originais.
 */
public record SanitizedPhoto(PhotoFormat format, int width, int height, byte[] content) {

    public SanitizedPhoto {
        Objects.requireNonNull(format);
        Objects.requireNonNull(content);
    }

    /** Tamanho final, em bytes. */
    public int size() {
        return content.length;
    }

    /** Não expõe o conteúdo. */
    @Override
    public String toString() {
        return "SanitizedPhoto[format=" + format + ", width=" + width + ", height=" + height
                + ", size=" + content.length + "]";
    }
}

package com.denguard.photo.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * Formatos de foto aceitos, reconhecidos pela assinatura real do conteúdo (os primeiros bytes),
 * nunca pelo nome do arquivo nem pelo {@code Content-Type} enviado pelo cliente.
 */
public enum PhotoFormat {

    JPEG("jpg", "jpeg", "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
    PNG("png", "png", "image/png", new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});

    private final String extension;
    private final String imageIoName;
    private final String mediaType;
    private final byte[] signature;

    PhotoFormat(String extension, String imageIoName, String mediaType, byte[] signature) {
        this.extension = extension;
        this.imageIoName = imageIoName;
        this.mediaType = mediaType;
        this.signature = signature;
    }

    /** Tipo de mídia da resposta que devolve a foto. */
    public String mediaType() {
        return mediaType;
    }

    /**
     * Formato de uma foto já guardada, pela extensão da chave (gerada pelo servidor na gravação).
     *
     * @throws IllegalArgumentException se a chave não terminar numa extensão conhecida
     */
    public static PhotoFormat ofKey(String key) {
        return Arrays.stream(values())
                .filter(format -> key != null && key.endsWith("." + format.extension))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Chave de foto sem formato conhecido"));
    }

    /** Extensão usada na chave do arquivo guardado. */
    public String extension() {
        return extension;
    }

    /** Nome do formato no {@code javax.imageio}. */
    String imageIoName() {
        return imageIoName;
    }

    /** Formato cuja assinatura abre o conteúdo, se houver. */
    public static Optional<PhotoFormat> detect(byte[] content) {
        return Arrays.stream(values()).filter(format -> format.matches(content)).findFirst();
    }

    private boolean matches(byte[] content) {
        return content.length >= signature.length
                && Arrays.equals(content, 0, signature.length, signature, 0, signature.length);
    }
}

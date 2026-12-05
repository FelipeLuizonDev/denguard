package com.denguard.photo.service;

import com.denguard.photo.domain.PhotoRejectedException;
import com.denguard.photo.domain.PhotoValidator;
import com.denguard.photo.domain.SanitizedPhoto;
import com.denguard.photo.repository.PhotoFileRepository;
import com.denguard.shared.error.ApiException;
import com.denguard.shared.error.ErrorCode;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Fotos das denúncias: valida pelo conteúdo, regrava sem metadados e guarda em disco.
 * Recebe só os bytes; o nome original do arquivo nunca chega aqui nem aos logs.
 */
@Service
public class PhotoService {

    private static final Logger log = LoggerFactory.getLogger(PhotoService.class);

    private final PhotoValidator validator;
    private final PhotoFileRepository repository;

    public PhotoService(PhotoValidator validator, PhotoFileRepository repository) {
        this.validator = validator;
        this.repository = repository;
    }

    /**
     * @return a chave da foto guardada
     * @throws ApiException {@code INVALID_PHOTO} ou {@code PHOTO_TOO_LARGE} se a foto for recusada
     */
    public String store(byte[] content) {
        SanitizedPhoto photo;
        try {
            photo = validator.sanitize(content);
        } catch (PhotoRejectedException e) {
            log.info("Foto recusada ({}): {}", e.reason(), e.getMessage());
            throw new ApiException(e.reason() == PhotoRejectedException.Reason.TOO_LARGE
                    ? ErrorCode.PHOTO_TOO_LARGE
                    : ErrorCode.INVALID_PHOTO);
        }
        String key = repository.save(photo);
        log.info("Foto guardada: chave={}, formato={}, {}x{}, {} bytes",
                key, photo.format(), photo.width(), photo.height(), photo.size());
        return key;
    }

    /** Conteúdo da foto, ou vazio se não existir. */
    public Optional<byte[]> load(String key) {
        return repository.load(key);
    }

    /** Apaga a foto (idempotente), por exemplo quando a gravação da denúncia falha. */
    public void delete(String key) {
        repository.delete(key);
    }
}

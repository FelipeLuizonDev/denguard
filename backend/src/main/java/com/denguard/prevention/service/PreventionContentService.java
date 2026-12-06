package com.denguard.prevention.service;

import com.denguard.config.DenguardProperties;
import com.denguard.prevention.domain.PreventionContent;
import com.denguard.prevention.domain.PreventionContentValidator;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;

/**
 * Fornece o conteúdo de prevenção vigente (RF12). O pacote é lido e conferido uma vez, na subida: se a versão
 * configurada não existir ou o pacote for inválido, a aplicação não inicia e a mensagem lista todos os problemas.
 */
@Service
public class PreventionContentService {

    private final PreventionContent content;

    @Autowired
    public PreventionContentService(DenguardProperties properties, ResourceLoader resourceLoader,
            ObjectMapper objectMapper, Clock clock) {
        this(properties.prevention().contentVersion(), resourceLoader, objectMapper, clock);
    }

    PreventionContentService(String version, ResourceLoader resourceLoader, ObjectMapper objectMapper,
            Clock clock) {
        PreventionContent loaded = load(version, resourceLoader, objectMapper);
        List<String> problems = PreventionContentValidator.validate(loaded, version, LocalDate.now(clock));
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Pacote de conteúdo de prevenção " + version + " inválido:\n- "
                    + String.join("\n- ", problems));
        }
        this.content = loaded;
    }

    /** Pacote vigente, já conferido. */
    public PreventionContent content() {
        return content;
    }

    private static PreventionContent load(String version, ResourceLoader resourceLoader, ObjectMapper objectMapper) {
        Resource resource = resourceLoader.getResource("classpath:prevention/" + version + ".json");
        if (!resource.exists()) {
            throw new IllegalStateException("Pacote de conteúdo de prevenção não encontrado para a versão " + version);
        }
        try (InputStream input = resource.getInputStream()) {
            return objectMapper.readerFor(PreventionContent.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(input);
        } catch (IOException | JacksonException e) {
            throw new IllegalStateException("Pacote de conteúdo de prevenção " + version + " ilegível: "
                    + e.getMessage(), e);
        }
    }
}

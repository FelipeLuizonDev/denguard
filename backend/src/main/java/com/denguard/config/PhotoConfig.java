package com.denguard.config;

import com.denguard.photo.domain.PhotoValidator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Validador de fotos (RNF11): regra pura do domínio, exposta como bean.
 */
@Configuration(proxyBeanMethods = false)
public class PhotoConfig {

    @Bean
    PhotoValidator photoValidator() {
        return new PhotoValidator();
    }
}

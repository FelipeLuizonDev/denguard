package com.denguard.prevention.controller;

import com.denguard.prevention.dto.PreventionArticleResponse;
import com.denguard.prevention.dto.PreventionListResponse;
import com.denguard.prevention.service.PreventionContentService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Rotas públicas do conteúdo de prevenção (RF12). O conteúdo só muda com uma nova versão da aplicação,
 * por isso pode ficar uma hora em cache.
 */
@RestController
@RequestMapping("/api/public/prevention")
public class PreventionController {

    /** Uma hora de cache público. */
    static final String CACHE = "public, max-age=3600";

    private final PreventionContentService preventionContentService;

    public PreventionController(PreventionContentService preventionContentService) {
        this.preventionContentService = preventionContentService;
    }

    @GetMapping
    public ResponseEntity<PreventionListResponse> list() {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, CACHE).body(preventionContentService.list());
    }

    @GetMapping("/{slug}")
    public ResponseEntity<PreventionArticleResponse> article(@PathVariable String slug) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, CACHE).body(preventionContentService.article(slug));
    }
}

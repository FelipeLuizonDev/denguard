package com.denguard.report.controller;

import com.denguard.report.dto.PublicMapPointResponse;
import com.denguard.report.service.PublicMapService;
import com.denguard.shared.web.PageResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mapa público de denúncias (RF04). Sem login: o prefixo {@code /api/public/**} é liberado na segurança.
 */
@RestController
public class PublicMapController {

    private final PublicMapService mapService;

    public PublicMapController(PublicMapService mapService) {
        this.mapService = mapService;
    }

    @GetMapping("/api/public/map")
    public PageResponse<PublicMapPointResponse> map(
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size) {
        return mapService.points(page, size);
    }
}

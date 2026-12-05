package com.denguard.region.controller;

import com.denguard.region.dto.RegionResponse;
import com.denguard.region.service.RegionService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Rota pública com as regiões atendidas, para o app e o painel mostrarem a área de atendimento.
 */
@RestController
public class RegionController {

    private final RegionService regionService;

    public RegionController(RegionService regionService) {
        this.regionService = regionService;
    }

    @GetMapping("/api/public/regions")
    public List<RegionResponse> list() {
        return regionService.list();
    }
}

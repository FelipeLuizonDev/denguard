package com.denguard.region.service;

import com.denguard.region.domain.GeoPoint;
import com.denguard.region.domain.Region;
import com.denguard.region.domain.RegionCatalog;
import com.denguard.region.dto.RegionResponse;
import com.denguard.region.repository.RegionRepository;
import com.denguard.shared.error.ApiException;
import com.denguard.shared.error.ErrorCode;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Regiões da área de atendimento. O catálogo é lido do banco uma vez, na subida, e conferido:
 * limites inválidos ou regiões sobrepostas impedem a aplicação de iniciar.
 */
@Service
public class RegionService {

    private static final Logger log = LoggerFactory.getLogger(RegionService.class);

    private final RegionCatalog catalog;

    public RegionService(RegionRepository regionRepository) {
        this.catalog = new RegionCatalog(regionRepository.findAll());
        if (catalog.isEmpty()) {
            log.warn("Nenhuma região cadastrada: toda denúncia será recusada como fora da área atendida");
        } else {
            log.info("Catálogo de regiões carregado com {} região(ões)", catalog.all().size());
        }
    }

    /**
     * Região que contém o ponto.
     *
     * @throws ApiException {@code OUTSIDE_SERVICE_AREA} se o ponto não estiver em nenhuma região
     */
    public Region locate(GeoPoint point) {
        return catalog.locate(point).orElseThrow(() -> new ApiException(ErrorCode.OUTSIDE_SERVICE_AREA));
    }

    /** Regiões atendidas, em ordem de nome. */
    public List<RegionResponse> list() {
        return catalog.all().stream().map(RegionResponse::from).toList();
    }
}

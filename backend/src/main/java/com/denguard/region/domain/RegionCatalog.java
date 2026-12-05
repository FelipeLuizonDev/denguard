package com.denguard.region.domain;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Conjunto das regiões atendidas, conferido na criação: limites válidos e nenhuma sobreposição.
 * Com isso, um ponto pertence a no máximo uma região.
 */
public final class RegionCatalog {

    private final List<Region> regions;

    /**
     * @throws IllegalStateException se alguma região tiver limites inválidos ou se duas regiões se sobrepuserem;
     *         a mensagem cita os nomes
     */
    public RegionCatalog(List<Region> regions) {
        List<Region> sorted = regions.stream().sorted(Comparator.comparing(Region::getName)).toList();
        for (Region region : sorted) {
            if (!region.hasValidBounds()) {
                throw new IllegalStateException("Região \"" + region.getName()
                        + "\" tem limites inválidos (mínimo deve ser menor que máximo, dentro das faixas)");
            }
        }
        for (int i = 0; i < sorted.size(); i++) {
            for (int j = i + 1; j < sorted.size(); j++) {
                if (sorted.get(i).overlaps(sorted.get(j))) {
                    throw new IllegalStateException("Regiões \"" + sorted.get(i).getName() + "\" e \""
                            + sorted.get(j).getName() + "\" se sobrepõem");
                }
            }
        }
        this.regions = sorted;
    }

    /** Região que contém o ponto, se houver. */
    public Optional<Region> locate(GeoPoint point) {
        return regions.stream().filter(region -> region.contains(point)).findFirst();
    }

    /** Todas as regiões, em ordem de nome. */
    public List<Region> all() {
        return regions;
    }

    public boolean isEmpty() {
        return regions.isEmpty();
    }
}

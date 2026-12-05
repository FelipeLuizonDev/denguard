package com.denguard.region.repository;

import com.denguard.region.domain.Region;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Acesso à tabela regions (somente leitura na aplicação; as regiões mudam por migration).
 */
public interface RegionRepository extends JpaRepository<Region, UUID> {
}

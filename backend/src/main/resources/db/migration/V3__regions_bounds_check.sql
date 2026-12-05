-- Limites de região coerentes (T1.04): mínimo menor que máximo e dentro das faixas de latitude e longitude.
-- A sobreposição entre regiões é conferida na subida da API (RegionCatalog), não aqui.
ALTER TABLE regions
    ADD CONSTRAINT ck_regions_bounds CHECK (
        lat_min < lat_max
        AND lon_min < lon_max
        AND lat_min >= -90 AND lat_max <= 90
        AND lon_min >= -180 AND lon_max <= 180
    );

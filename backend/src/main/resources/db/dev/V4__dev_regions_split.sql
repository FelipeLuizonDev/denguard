-- Zonas de desenvolvimento (T1.10): o retângulo de Americana dividido em 4 quadrantes fictícios, para a análise
-- por região fazer sentido. Não são regiões administrativas; os limites reais entram em db/migration (T1.21).
-- Divisas em latitude -22.735 e longitude -47.32; a área total continua a mesma da V2.
UPDATE regions
SET name = 'Americana Sudoeste', lat_min = -22.80, lat_max = -22.735, lon_min = -47.40, lon_max = -47.32
WHERE id = '00000000-0000-0000-0000-000000000001';

INSERT INTO regions (id, name, lat_min, lat_max, lon_min, lon_max) VALUES
    ('00000000-0000-0000-0000-000000000002', 'Americana Noroeste', -22.735, -22.67, -47.40, -47.32),
    ('00000000-0000-0000-0000-000000000003', 'Americana Nordeste', -22.735, -22.67, -47.32, -47.24),
    ('00000000-0000-0000-0000-000000000004', 'Americana Sudeste',  -22.80, -22.735, -47.32, -47.24);

package com.denguard.region.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Ponto geográfico, pertencer a uma região e catálogo de regiões (T1.04), sem Spring.
 */
class RegionDomainTest {

    /** Região de -1 a 1 em latitude e longitude. */
    private static Region square(String name, double latMin, double latMax, double lonMin, double lonMax) {
        return new Region(UUID.randomUUID(), name, latMin, latMax, lonMin, lonMax);
    }

    @Test
    void scn_rf03_9_geoPointRejectsOutOfRangeAndNonFiniteValues() {
        assertThat(new GeoPoint(-90, 180)).isNotNull();
        assertThat(new GeoPoint(90, -180)).isNotNull();

        for (double[] invalid : new double[][] {
                {90.0001, 0}, {-91, 0}, {0, 180.5}, {0, -181},
                {Double.NaN, 0}, {0, Double.NaN}, {Double.POSITIVE_INFINITY, 0}, {0, Double.NEGATIVE_INFINITY}}) {
            assertThatThrownBy(() -> new GeoPoint(invalid[0], invalid[1]))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void scn_rf03_9_geoPointReportsInvalidFieldsAsMessageKeys() {
        assertThat(GeoPoint.violations(-22.7, -47.3)).isEmpty();
        assertThat(GeoPoint.violations(null, null))
                .containsEntry("latitude", "validation.required")
                .containsEntry("longitude", "validation.required");
        assertThat(GeoPoint.violations(91.0, Double.NaN))
                .containsEntry("latitude", "validation.latitude.range")
                .containsEntry("longitude", "validation.longitude.range");
    }

    @Test
    void scn_rnf11_2_pointBelongsToRegionWithHalfOpenBounds() {
        Region region = square("Centro", -1, 1, -1, 1);

        assertThat(region.contains(new GeoPoint(0, 0))).isTrue();
        assertThat(region.contains(new GeoPoint(-1, -1))).isTrue();
        assertThat(region.contains(new GeoPoint(1, 0))).isFalse();
        assertThat(region.contains(new GeoPoint(0, 1))).isFalse();
        assertThat(region.contains(new GeoPoint(2, 0))).isFalse();
        assertThat(region.contains(new GeoPoint(0, -1.0001))).isFalse();
    }

    @Test
    void scn_rnf11_2_sharedBorderBelongsToExactlyOneRegion() {
        Region south = square("Sul", -1, 0, -1, 1);
        Region north = square("Norte", 0, 1, -1, 1);
        RegionCatalog catalog = new RegionCatalog(List.of(south, north));

        assertThat(catalog.locate(new GeoPoint(0, 0.5))).contains(north);
        assertThat(catalog.locate(new GeoPoint(-0.5, 0.5))).contains(south);
        assertThat(catalog.locate(new GeoPoint(5, 5))).isEmpty();
    }

    @Test
    void scn_rf03_10_catalogRejectsInvertedOrOutOfRangeBounds() {
        assertThatThrownBy(() -> new RegionCatalog(List.of(square("Invertida", 1, -1, -1, 1))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Invertida");
        assertThatThrownBy(() -> new RegionCatalog(List.of(square("Plana", 0, 0, -1, 1))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Plana");
        assertThatThrownBy(() -> new RegionCatalog(List.of(square("Fora", 80, 95, -1, 1))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Fora");
    }

    @Test
    void scn_rf03_10_catalogRejectsOverlappingRegions() {
        Region first = square("Primeira", -1, 1, -1, 1);
        Region second = square("Segunda", 0.5, 2, 0.5, 2);

        assertThatThrownBy(() -> new RegionCatalog(List.of(first, second)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Primeira")
                .hasMessageContaining("Segunda");
    }

    @Test
    void scn_rf03_10_catalogAcceptsTouchingRegionsAndEmptyList() {
        Region west = square("Oeste", -1, 1, -1, 0);
        Region east = square("Leste", -1, 1, 0, 1);

        RegionCatalog catalog = new RegionCatalog(List.of(west, east));
        assertThat(catalog.all()).extracting(Region::getName).containsExactly("Leste", "Oeste");
        assertThat(new RegionCatalog(List.of()).isEmpty()).isTrue();
    }
}

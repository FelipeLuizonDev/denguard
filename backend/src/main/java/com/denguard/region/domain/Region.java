package com.denguard.region.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import java.util.UUID;

/**
 * Região da área de atendimento (tabela regions): um retângulo em latitude e longitude.
 * Só muda por migration; a aplicação apenas lê.
 */
@Entity
@Table(name = "regions")
public class Region {

    @Id
    private UUID id;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(name = "lat_min", nullable = false)
    private double latMin;

    @Column(name = "lat_max", nullable = false)
    private double latMax;

    @Column(name = "lon_min", nullable = false)
    private double lonMin;

    @Column(name = "lon_max", nullable = false)
    private double lonMax;

    /** Exigido pelo JPA. */
    protected Region() {
    }

    public Region(UUID id, String name, double latMin, double latMax, double lonMin, double lonMax) {
        this.id = Objects.requireNonNull(id);
        this.name = Objects.requireNonNull(name);
        this.latMin = latMin;
        this.latMax = latMax;
        this.lonMin = lonMin;
        this.lonMax = lonMax;
    }

    /**
     * Intervalo semiaberto: inclui as bordas sul e oeste ({@code min}) e exclui as bordas norte e leste
     * ({@code max}), para que duas regiões vizinhas nunca disputem o mesmo ponto.
     */
    public boolean contains(GeoPoint point) {
        return point.latitude() >= latMin && point.latitude() < latMax
                && point.longitude() >= lonMin && point.longitude() < lonMax;
    }

    /** Indica se as áreas se sobrepõem; regiões que só encostam na borda não se sobrepõem. */
    public boolean overlaps(Region other) {
        return latMin < other.latMax && other.latMin < latMax
                && lonMin < other.lonMax && other.lonMin < lonMax;
    }

    /** Limites ordenados (mínimo menor que máximo) e dentro das faixas de latitude e longitude. */
    public boolean hasValidBounds() {
        return latMin < latMax && lonMin < lonMax
                && GeoPoint.validLatitude(latMin) && GeoPoint.validLatitude(latMax)
                && GeoPoint.validLongitude(lonMin) && GeoPoint.validLongitude(lonMax);
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public double getLatMin() {
        return latMin;
    }

    public double getLatMax() {
        return latMax;
    }

    public double getLonMin() {
        return lonMin;
    }

    public double getLonMax() {
        return lonMax;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof Region region && id != null && id.equals(region.id));
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return "Region[id=" + id + ", name=" + name + "]";
    }
}

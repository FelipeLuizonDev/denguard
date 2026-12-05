package com.denguard.region.dto;

/**
 * Limites de uma região em graus decimais. O ponto pertence à região se
 * {@code latMin <= latitude < latMax} e {@code lonMin <= longitude < lonMax}.
 */
public record RegionBoundsResponse(double latMin, double latMax, double lonMin, double lonMax) {
}

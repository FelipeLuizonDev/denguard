package com.denguard.region.domain;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/**
 * Ponto geográfico em graus decimais (WGS 84): latitude de -90 a 90 e longitude de -180 a 180, sempre finitas.
 */
public record GeoPoint(double latitude, double longitude) {

    public GeoPoint {
        if (!validLatitude(latitude) || !validLongitude(longitude)) {
            throw new IllegalArgumentException("Coordenada fora da faixa válida");
        }
    }

    /**
     * Valida coordenadas recebidas da API, campo a campo.
     *
     * @return violações por campo ({@code latitude}, {@code longitude}) como chaves de mensagem; vazio se válidas
     */
    public static Map<String, String> violations(Double latitude, Double longitude) {
        Map<String, String> violations = new TreeMap<>();
        if (latitude == null) {
            violations.put("latitude", "validation.required");
        } else if (!validLatitude(latitude)) {
            violations.put("latitude", "validation.latitude.range");
        }
        if (longitude == null) {
            violations.put("longitude", "validation.required");
        } else if (!validLongitude(longitude)) {
            violations.put("longitude", "validation.longitude.range");
        }
        return Collections.unmodifiableMap(violations);
    }

    static boolean validLatitude(double value) {
        return Double.isFinite(value) && value >= -90 && value <= 90;
    }

    static boolean validLongitude(double value) {
        return Double.isFinite(value) && value >= -180 && value <= 180;
    }
}

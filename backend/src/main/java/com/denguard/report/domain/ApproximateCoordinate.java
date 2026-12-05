package com.denguard.report.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Coordenada aproximada do mapa público (RNF10): 3 casas decimais, cerca de 110 m. O meio é arredondado para
 * longe do zero sobre o valor decimal, para que o resultado não dependa da representação binária do double.
 */
public final class ApproximateCoordinate {

    /** Casas decimais mantidas na resposta pública. */
    public static final int SCALE = 3;

    private ApproximateCoordinate() {
    }

    /**
     * @param exact latitude ou longitude exata
     * @return o valor com no máximo {@value #SCALE} casas decimais
     * @throws IllegalArgumentException se o valor não for finito
     */
    public static double round(double exact) {
        if (!Double.isFinite(exact)) {
            throw new IllegalArgumentException("coordenada deve ser um número finito");
        }
        return BigDecimal.valueOf(exact).setScale(SCALE, RoundingMode.HALF_UP).doubleValue();
    }
}

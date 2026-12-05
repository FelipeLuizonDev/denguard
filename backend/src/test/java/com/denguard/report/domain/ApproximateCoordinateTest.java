package com.denguard.report.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Coordenada aproximada do mapa público (T1.09, RNF10): 3 casas decimais, meio arredondado para longe do zero.
 */
class ApproximateCoordinateTest {

    @ParameterizedTest
    @CsvSource({
            "-22.73949, -22.739",
            "-22.7395, -22.740",
            "-47.3314, -47.331",
            "-22.739, -22.739",
            "22.7395, 22.740",
            "22.73949, 22.739",
            "-47.331999, -47.332",
            "0.0004, 0.0"
    })
    void scn_rf04_4_roundsToThreeDecimalPlaces(double exact, double expected) {
        assertThat(ApproximateCoordinate.round(exact)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(doubles = {-22.7394917, -47.3317777, -22.1234567, 179.9999, -89.99951})
    void scn_rf04_4_resultNeverHasMoreThanThreeDecimalPlaces(double exact) {
        double rounded = ApproximateCoordinate.round(exact);

        assertThat(BigDecimal.valueOf(rounded).stripTrailingZeros().scale()).isLessThanOrEqualTo(3);
        assertThat(Math.abs(rounded - exact)).isLessThanOrEqualTo(0.0005);
    }

    @Test
    void scn_rf04_4_rejectsValuesThatAreNotFinite() {
        assertThatIllegalArgumentException().isThrownBy(() -> ApproximateCoordinate.round(Double.NaN));
        assertThatIllegalArgumentException().isThrownBy(() -> ApproximateCoordinate.round(Double.POSITIVE_INFINITY));
    }
}

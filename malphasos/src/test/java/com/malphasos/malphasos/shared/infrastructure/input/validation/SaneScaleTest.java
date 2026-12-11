package com.malphasos.malphasos.shared.infrastructure.input.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La puerta dice lo mismo que el dominio (2026-12-10): {@code @SaneScale} rechaza también un exponente desorbitado
 * —{@code 1e100000000}—, y su mensaje decía solo «más de 18 decimales».
 */
class SaneScaleTest {

    private final SaneScaleValidator validador = new SaneScaleValidator();

    @Test
    @DisplayName("el mensaje dice los dos limites: los decimales y el exponente")
    void elMensajeDiceLosDosLimites() throws NoSuchMethodException {
        assertThat(SaneScale.class.getMethod("message").getDefaultValue()).isEqualTo(
                "El número tiene una escala fuera de lo razonable: no se admiten más de 18 decimales ni un exponente"
                        + " mayor que 18");
    }

    @Test
    @DisplayName("deja pasar nulo y hasta 18 en los dos sentidos, y rechaza 19 en cualquiera de los dos")
    void losLimites() {
        assertThat(validador.isValid(null, null)).isTrue();
        for (String valido : List.of("0.123456789012345678", "1E+18")) {
            assertThat(validador.isValid(new BigDecimal(valido), null)).as(valido).isTrue();
        }
        for (String invalido : List.of("0.1234567890123456789", "1E+19", "1e-100000000", "1e100000000")) {
            assertThat(validador.isValid(new BigDecimal(invalido), null)).as(invalido).isFalse();
        }
    }
}

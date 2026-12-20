package com.malphasos.malphasos.equipment.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.domain.magnitude.UnitConverter;
import com.malphasos.malphasos.equipment.domain.referenceStandard.UnitOption;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Los bordes del conversor de unidades y de la unidad que se ofrece a la IA (QA, segunda ronda completa, 2026-12-20):
 * cada caso mata una mutación que la batería dejaba pasar. Los factores son los de V78.
 */
class UnitConverterEdgesQaTest {

    private static final UUID MASA = UUID.fromString("00000000-0000-0000-0000-0000000a55a1");
    private static final UUID PRESION = UUID.fromString("00000000-0000-0000-0000-0000000b4e51");

    @Test
    @DisplayName("sin valor no hay conversión, y no falla")
    void sinValor() {
        assertThat(UnitConverter.convert(null, MASA, BigDecimal.ONE, MASA, new BigDecimal("1000"))).isEmpty();
    }

    @Test
    @DisplayName("con el mismo factor devuelve el valor tal cual, con sus ceros")
    void mismoFactor() {
        BigDecimal valor = new BigDecimal("0.30");

        assertThat(UnitConverter.convert(valor, MASA, BigDecimal.ONE, MASA, new BigDecimal("1.000")))
                .hasValueSatisfying(r -> assertThat(r).isEqualTo(new BigDecimal("0.30")));
    }

    @Test
    @DisplayName("una conversión que no termina se calcula con 34 cifras hacia arriba")
    void treintaYCuatroHaciaArriba() {
        BigDecimal kPa = new BigDecimal("1000");
        BigDecimal mmHg = new BigDecimal("133.322387415");
        BigDecimal esperado = BigDecimal.ONE.multiply(kPa).divide(mmHg, new MathContext(34, RoundingMode.UP))
                .stripTrailingZeros();

        BigDecimal dos = new BigDecimal("2");
        BigDecimal esperadoDeDos = dos.multiply(kPa).divide(mmHg, new MathContext(34, RoundingMode.UP))
                .stripTrailingZeros();

        assertThat(UnitConverter.convert(BigDecimal.ONE, PRESION, kPa, PRESION, mmHg))
                .hasValueSatisfying(r -> assertThat(r).isEqualTo(esperado));
        assertThat(UnitConverter.convert(dos, PRESION, kPa, PRESION, mmHg))
                .hasValueSatisfying(r -> assertThat(r).isEqualTo(new BigDecimal("15.00123151691312667902542450132137")));
        assertThat(esperadoDeDos).isEqualTo(new BigDecimal("15.00123151691312667902542450132137"));
    }

    @Test
    @DisplayName("el resultado nunca lleva escala negativa: 1 kg son 1000 g, no 1E+3")
    void sinEscalaNegativa() {
        assertThat(UnitConverter.convert(BigDecimal.ONE, MASA, new BigDecimal("1000"), MASA, BigDecimal.ONE))
                .hasValueSatisfying(r -> {
                    assertThat(r.scale()).isGreaterThanOrEqualTo(0);
                    assertThat(r.toString()).isEqualTo("1000");
                });
    }

    @Test
    @DisplayName("sin magnitud no se convierte, aunque las dos sean nulas")
    void sinMagnitud() {
        assertThat(UnitConverter.convertibles(null, BigDecimal.ONE, null, BigDecimal.TEN)).isFalse();
    }

    @Test
    @DisplayName("un factor cero o negativo, de origen o de destino, no convierte")
    void factorQueNoSirve() {
        assertThat(UnitConverter.convertibles(MASA, BigDecimal.ZERO, MASA, BigDecimal.ONE)).isFalse();
        assertThat(UnitConverter.convertibles(MASA, new BigDecimal("-1"), MASA, BigDecimal.ONE)).isFalse();
        assertThat(UnitConverter.convertibles(MASA, BigDecimal.ONE, MASA, BigDecimal.ZERO)).isFalse();
        assertThat(UnitConverter.convertibles(MASA, BigDecimal.ONE, MASA, new BigDecimal("-1"))).isFalse();
        assertThat(UnitConverter.convertibles(MASA, BigDecimal.ONE, MASA, BigDecimal.TEN)).isTrue();
    }

    @Test
    @DisplayName("una etiqueta en blanco se reemplaza por el símbolo")
    void etiquetaEnBlanco() {
        assertThat(new UnitOption(UUID.randomUUID(), "g", "   ", MASA, BigDecimal.ONE).etiqueta()).isEqualTo("g");
    }

    @Test
    @DisplayName("una unidad sin magnitud, o con un factor que no es positivo, no se convierte")
    void unidadNoConvertible() {
        assertThat(new UnitOption(UUID.randomUUID(), "g", null, null, BigDecimal.ONE).convertible()).isFalse();
        assertThat(new UnitOption(UUID.randomUUID(), "g", null, MASA, BigDecimal.ZERO).convertible()).isFalse();
        assertThat(new UnitOption(UUID.randomUUID(), "g", null, MASA, new BigDecimal("-2")).convertible()).isFalse();
        assertThat(new UnitOption(UUID.randomUUID(), "g", null, MASA, BigDecimal.ONE).convertible()).isTrue();
    }
}

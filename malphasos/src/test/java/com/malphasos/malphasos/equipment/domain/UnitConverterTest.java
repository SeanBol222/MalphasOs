package com.malphasos.malphasos.equipment.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.magnitude.UnitConverter;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Convertir un valor entre unidades de una misma magnitud con sus factores (V78): exacto, y solo si se puede. */
class UnitConverterTest {

    private static final UUID MASA = UUID.randomUUID();
    private static final UUID PRESION = UUID.randomUUID();
    private static final UUID HUMEDAD = UUID.randomUUID();
    private static final UUID TEMPERATURA = UUID.randomUUID();

    private static MeasurementUnit unidad(UUID magnitud, String simbolo, String factor) {
        return new MeasurementUnit(UUID.randomUUID(), magnitud, simbolo, simbolo, true,
                factor == null ? null : new BigDecimal(factor));
    }

    private static final MeasurementUnit MG = unidad(MASA, "mg", "0.001");
    private static final MeasurementUnit G = unidad(MASA, "g", "1");
    private static final MeasurementUnit KG = unidad(MASA, "kg", "1000");
    private static final MeasurementUnit MMHG = unidad(PRESION, "mmHg", "133.322387415");
    private static final MeasurementUnit KPA = unidad(PRESION, "kPa", "1000");
    private static final MeasurementUnit PORCIENTO = unidad(HUMEDAD, "%", "1");
    private static final MeasurementUnit HR = unidad(HUMEDAD, "%HR", "1");
    private static final MeasurementUnit CELSIUS = unidad(TEMPERATURA, "°C", null);
    private static final MeasurementUnit FAHRENHEIT = unidad(TEMPERATURA, "°F", null);

    @Test
    @DisplayName("83 mg son 0.083 g, exactos")
    void miligramosAGramos() {
        assertThat(convertir(new BigDecimal("83"), MG, G)).hasValueSatisfying(
                v -> assertThat(v).isEqualByComparingTo("0.083"));
    }

    @Test
    @DisplayName("0.17 g son 0.00017 kg, y 2 kg son 2000 g")
    void gramosYKilos() {
        assertThat(convertir(new BigDecimal("0.17"), G, KG)).hasValueSatisfying(
                v -> assertThat(v).isEqualByComparingTo("0.00017"));
        assertThat(convertir(new BigDecimal("2"), KG, G)).hasValueSatisfying(
                v -> assertThat(v).isEqualByComparingTo("2000"));
    }

    @Test
    @DisplayName("1 mmHg son 0.133322387415 kPa; y de vuelta, sin quedar por debajo")
    void presion() {
        assertThat(convertir(BigDecimal.ONE, MMHG, KPA)).hasValueSatisfying(
                v -> assertThat(v).isEqualByComparingTo("0.133322387415"));
        assertThat(convertir(BigDecimal.ONE, KPA, MMHG)).hasValueSatisfying(v -> {
            assertThat(v.multiply(new BigDecimal("133.322387415"))).isGreaterThanOrEqualTo(new BigDecimal("1000"));
            assertThat(v.precision()).isLessThanOrEqualTo(34);
        });
    }

    @Test
    @DisplayName("% y %HR de la humedad relativa son lo mismo")
    void porCientoAHumedad() {
        assertThat(convertir(new BigDecimal("1.5"), PORCIENTO, HR)).hasValueSatisfying(
                v -> assertThat(v).isEqualByComparingTo("1.5"));
    }

    @Test
    @DisplayName("sin factor no se convierte: °C a °F")
    void sinFactor() {
        assertThat(convertir(BigDecimal.ONE, CELSIUS, FAHRENHEIT)).isEmpty();
        assertThat(convertir(BigDecimal.ONE, G, unidad(MASA, "oz", null))).isEmpty();
    }

    @Test
    @DisplayName("entre magnitudes distintas no se convierte, aunque las dos tengan factor")
    void magnitudesDistintas() {
        assertThat(convertir(BigDecimal.ONE, G, KPA)).isEmpty();
        assertThat(convertir(BigDecimal.ONE, HR, G)).isEmpty();
    }

    private static java.util.Optional<BigDecimal> convertir(BigDecimal valor, MeasurementUnit origen,
                                                             MeasurementUnit destino) {
        return UnitConverter.convert(valor, origen.magnitudId(), origen.factorConversion(), destino.magnitudId(),
                destino.factorConversion());
    }
}

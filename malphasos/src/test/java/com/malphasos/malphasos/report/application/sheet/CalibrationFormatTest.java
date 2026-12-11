package com.malphasos.malphasos.report.application.sheet;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationFormat;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Cómo escribe el informe de calibración sus números (2026-12-11): coma, «+» o «−», «±», y sin redondear nada.
 */
class CalibrationFormatTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', value = {
            "1.00 | +1,00",
            "0.2 | +0,2",
            "-2.0 | −2,0",
            "-0.100 | −0,100",
            // Un error nulo no lleva signo, con los ceros que traiga.
            "0.000 | 0,000",
            "0.00 | 0,00",
            "1234.5 | +1234,5"})
    @DisplayName("el error lleva «+» si es positivo, «−» tipográfico si es negativo y nada si es cero")
    void error(String plano, String impreso) {
        assertThat(CalibrationFormat.error(plano)).isEqualTo(impreso);
    }

    @Test
    @DisplayName("la U lleva «±» y la coma, y la media y la s solo la coma: el texto exacto que dio la calibración")
    void incertidumbreYMedia() {
        assertThat(CalibrationFormat.incertidumbre("0.31")).isEqualTo("±0,31");
        assertThat(CalibrationFormat.numero("20.48")).isEqualTo("20,48");
        assertThat(CalibrationFormat.numero("0.0")).isEqualTo("0,0");
        assertThat(CalibrationFormat.numero("-0.5")).isEqualTo("−0,5");
    }

    @Test
    @DisplayName("sin resultado, la raya")
    void sinResultado() {
        assertThat(CalibrationFormat.error(null)).isEqualTo("—");
        assertThat(CalibrationFormat.incertidumbre(null)).isEqualTo("—");
        assertThat(CalibrationFormat.numero(null)).isEqualTo("—");
        assertThat(CalibrationFormat.medido(null, BigDecimal.ONE)).isEqualTo("—");
    }

    @ParameterizedTest(name = "{0} con d = {1} → {2}")
    @CsvSource(delimiter = '|', value = {
            // La base guarda seis decimales; se imprimen los de la resolución.
            "40.000000 | 0.100000 | 40,0",
            "59.900000 | 0.1 | 59,9",
            "54.000000 | 1.000000 | 54",
            // Más decimales que la resolución: se quedan, nunca se redondea una lectura.
            "20.450000 | 0.1 | 20,45",
            // Los ceros finales se quitan antes de completar: un cero anotado más allá de la resolución se va.
            "20.50 | 0.1 | 20,5",
            "100 | 0.01 | 100,00",
            "-20.5 | 0.1 | −20,5",
            "60 | | 60"})
    @DisplayName("lo medido se escribe con al menos los decimales de la resolución, completando con ceros")
    void medido(String valor, String resolucion, String impreso) {
        assertThat(CalibrationFormat.medido(new BigDecimal(valor), resolucion == null ? null : new BigDecimal(resolucion)))
                .isEqualTo(impreso);
    }

    @Test
    @DisplayName("el EMP lleva «±» y una † si es interpolado, sin los ceros de la base")
    void emp() {
        assertThat(CalibrationFormat.emp(new BigDecimal("3.000000"), false)).isEqualTo("±3");
        assertThat(CalibrationFormat.emp(new BigDecimal("0.500000"), true)).isEqualTo("±0,5 †");
        assertThat(CalibrationFormat.emp(null, false)).isEqualTo("—");
    }

    @Test
    @DisplayName("un valor limpio no tiene ceros de sobra ni notación científica")
    void limpio() {
        assertThat(CalibrationFormat.limpio(new BigDecimal("2.00"))).isEqualTo("2");
        assertThat(CalibrationFormat.limpio(new BigDecimal("100.000000"))).isEqualTo("100");
        assertThat(CalibrationFormat.limpio(new BigDecimal("0.012000"))).isEqualTo("0,012");
        assertThat(CalibrationFormat.conUnidad("0,1", "°C")).isEqualTo("0,1 °C");
        assertThat(CalibrationFormat.conUnidad("—", "°C")).isEqualTo("—");
    }

    @ParameterizedTest(name = "«{0}» → «{1}»")
    @CsvSource(delimiter = '|', value = {
            "Termohigrómetro digital KTJ TA218B | termohigrómetro digital KTJ TA218B",
            "Humedad relativa | humedad relativa",
            "Pesa 5 kg | pesa 5 kg",
            "Élite | élite",
            // Una sigla o una marca al principio se queda como se escribió.
            "KTJ TA218B | KTJ TA218B",
            "SpO2 | SpO2",
            "ECG de doce derivaciones | ECG de doce derivaciones",
            "ECG | ECG",
            "pH-metro | pH-metro",
            "Termómetro | termómetro",
            // Los nombres de los patrones en la base de desarrollo están todos en mayúsculas.
            "JUEGO DE PESAS | JUEGO DE PESAS",
            // Una fórmula: con una cifra, aunque no lleve otra mayúscula.
            "O2 | O2",
            "CO2 | CO2",
            "masa | masa",
            // Sin una palabra al principio: como se escribió, sin lanzar.
            "'' | ''",
            "' x' | ' x'"})
    @DisplayName("un nombre dentro de una frase va con minúscula inicial, salvo si empieza por una sigla, una marca o una fórmula")
    void enFrase(String nombre, String enFrase) {
        assertThat(CalibrationFormat.enFrase(nombre)).isEqualTo(enFrase);
    }
}

package com.malphasos.malphasos.report;

import static com.malphasos.malphasos.report.MismaCalibracion.assertDiceLoMismo;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * El ayudante que compara dos secciones de calibración (2026-12-18, D19) distingue de verdad dos distintas.
 * Cuatro pruebas de persistencia y de lectura lo usan para decir «se leyó lo mismo que se escribió»: si dijera
 * siempre que sí, las cuatro pasarían sin comprobar nada.
 */
class MismaCalibracionTest {

    private static final UUID TEMPERATURA = UUID.randomUUID();
    private static final UUID HUMEDAD = UUID.randomUUID();
    private static final UUID GRADOS = UUID.randomUUID();
    private static final UUID PORCIENTO = UUID.randomUUID();
    private static final UUID PUNTO_UNO = UUID.randomUUID();
    private static final UUID PUNTO_DOS = UUID.randomUUID();

    private static AmbientConditions condiciones(String temperaturaInicial) {
        return new AmbientConditions(new BigDecimal(temperaturaInicial), new BigDecimal("20.4"),
                new BigDecimal("55"), new BigDecimal("56"), null);
    }

    private static PointRecord punto(UUID id, String lectura) {
        return new PointRecord(id, new BigDecimal("20.0"), List.of(new PointReading(1, new BigDecimal(lectura))));
    }

    private static ParameterRecord temperatura(String resolucion, PointRecord... puntos) {
        return new ParameterRecord(TEMPERATURA, GRADOS, new BigDecimal(resolucion), List.of(), List.of(puntos));
    }

    private static ParameterRecord humedad() {
        return new ParameterRecord(HUMEDAD, PORCIENTO, new BigDecimal("0.1"), List.of(),
                List.of(punto(PUNTO_UNO, "50.2")));
    }

    private static CalibrationRecord base() {
        return new CalibrationRecord(condiciones("20.1"),
                List.of(temperatura("0.01", punto(PUNTO_UNO, "20.03"), punto(PUNTO_DOS, "30.05")), humedad()));
    }

    @Test
    @DisplayName("dos que dicen lo mismo pasan, aunque los parámetros y los puntos vuelvan en otro orden")
    void lasIgualesPasan() {
        CalibrationRecord desordenada = new CalibrationRecord(condiciones("20.10"),
                List.of(humedad(), temperatura("0.010", punto(PUNTO_DOS, "30.05"), punto(PUNTO_UNO, "20.03"))));

        assertThatCode(() -> assertDiceLoMismo(desordenada, base())).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("otras condiciones ambientales no pasan")
    void otrasCondiciones() {
        CalibrationRecord otra = base().con(condiciones("21.7"));

        assertThatThrownBy(() -> assertDiceLoMismo(otra, base())).isInstanceOf(AssertionError.class);
    }

    @Test
    @DisplayName("un parámetro de más en la leída no pasa, aunque los de la esperada estén todos")
    void unParametroDeMas() {
        CalibrationRecord esperada = new CalibrationRecord(condiciones("20.1"), List.of(humedad()));

        assertThatThrownBy(() -> assertDiceLoMismo(base(), esperada)).isInstanceOf(AssertionError.class);
    }

    @Test
    @DisplayName("un parámetro que falta en la leída no pasa, aunque las dos tengan los mismos parámetros en número")
    void unParametroQueFalta() {
        ParameterRecord otroParametro = new ParameterRecord(UUID.randomUUID(), PORCIENTO, new BigDecimal("0.1"),
                List.of(), List.of(punto(PUNTO_UNO, "50.2")));
        CalibrationRecord leida = new CalibrationRecord(condiciones("20.1"),
                List.of(temperatura("0.01", punto(PUNTO_UNO, "20.03"), punto(PUNTO_DOS, "30.05")), otroParametro));

        assertThatThrownBy(() -> assertDiceLoMismo(leida, base())).isInstanceOf(AssertionError.class);
    }

    @Test
    @DisplayName("una lectura distinta en un punto no pasa")
    void otraLectura() {
        CalibrationRecord leida = base().con(temperatura("0.01", punto(PUNTO_UNO, "20.03"), punto(PUNTO_DOS, "30.07")));

        assertThatThrownBy(() -> assertDiceLoMismo(leida, base())).isInstanceOf(AssertionError.class);
    }

    @Test
    @DisplayName("otra resolución del equipo no pasa")
    void otraResolucion() {
        CalibrationRecord leida = base().con(temperatura("0.1", punto(PUNTO_UNO, "20.03"), punto(PUNTO_DOS, "30.05")));

        assertThatThrownBy(() -> assertDiceLoMismo(leida, base())).isInstanceOf(AssertionError.class);
    }
}

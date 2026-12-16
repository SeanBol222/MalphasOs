package com.malphasos.malphasos.report.application.services.serviceReport.sheet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.malphasos.malphasos.report.application.model.CalibrationSheet.Columnas;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La estimación del ancho de la repetibilidad en columnas (revisión del lote B, 2026-12-15): signo a signo con lo
 * medido en Gotenberg, hacia arriba, y la regla de cuándo cabe. Que nunca se quede corta frente a Chromium lo prueba
 * {@code GotenbergCalibrationColumnsTest}.
 */
class CalibrationColumnsFitTest {

    private static Columnas columnas(String lectura, String media, int cargas) {
        List<Columnas.Carga> lista = new ArrayList<>();
        for (int i = 0; i < cargas; i++) {
            lista.add(new Columnas.Carga("X" + (i + 1), lectura, null, media, media, media, "±" + media, "±1", "Sí",
                    false, false));
        }
        List<Columnas.FilaDeLectura> lecturas = new ArrayList<>();
        for (int j = 0; j < 10; j++) {
            lecturas.add(new Columnas.FilaDeLectura(j + 1, Collections.nCopies(cargas, lectura)));
        }

        return new Columnas(lista, lecturas, null);
    }

    @Test
    @DisplayName("cada signo, al menos lo que mide en Archivo a 12 px")
    void signos() {
        assertThat(CalibrationColumnsFit.texto("0123456789")).isCloseTo(69, within(1e-9));
        assertThat(CalibrationColumnsFit.texto(",")).isGreaterThanOrEqualTo(2.99);
        assertThat(CalibrationColumnsFit.texto("±")).isGreaterThanOrEqualTo(7.50);
        assertThat(CalibrationColumnsFit.texto("−")).isGreaterThanOrEqualTo(7.50);
        assertThat(CalibrationColumnsFit.texto("+")).isGreaterThanOrEqualTo(8.25);
        assertThat(CalibrationColumnsFit.texto(null)).isZero();
    }

    @Test
    @DisplayName("tres cargas con pocas cifras caben; con once cifras por lectura, no")
    void cabeONo() {
        assertThat(CalibrationColumnsFit.cabe(columnas("120,0", "120,000", 3))).isTrue();
        assertThat(CalibrationColumnsFit.cabe(columnas("1000,000002", "1000,0000020", 3))).isFalse();
    }

    @Test
    @DisplayName("el borde: cabe mientras las dos tablas, los dos huecos y la gráfica mínima no pasan de 720")
    void elBorde() {
        Columnas una = columnas("200,0002", "200,00012", 3);
        double usado = Math.max(210, CalibrationColumnsFit.lecturas(una)) + CalibrationColumnsFit.resultados(una)
                + 2 * CalibrationColumnsFit.HUECO + CalibrationColumnsFit.GRAFICA_MINIMA;

        assertThat(CalibrationColumnsFit.cabe(una)).isEqualTo(usado <= CalibrationColumnsFit.ANCHO_UTIL);
        assertThat(CalibrationColumnsFit.lecturas(columnas("1", "1", 1)))
                .isLessThan(CalibrationColumnsFit.LECTURAS_MINIMA);
    }
}

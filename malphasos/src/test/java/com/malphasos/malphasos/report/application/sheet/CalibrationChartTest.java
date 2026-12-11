package com.malphasos.malphasos.report.application.sheet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.malphasos.malphasos.report.application.model.CalibrationSheet.Grafica;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Marca;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationChart;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationChart.Entrada;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La gráfica de una prueba de calibración (2026-12-11): el error como punto, la U como bigote y la banda del EMP de
 * cada punto, dibujados con lo impreso.
 */
class CalibrationChartTest {

    private static BigDecimal d(String valor) {
        return new BigDecimal(valor);
    }

    private static Entrada punto(String etiqueta, String e, String u, String emp, boolean conforme) {
        return new Entrada(etiqueta, e == null ? null : d(e), u == null ? null : d(u), d(emp), conforme);
    }

    @Test
    @DisplayName("sin ningún punto calculado no hay gráfica")
    void sinPuntos() {
        assertThat(CalibrationChart.of(List.of(punto("X1", null, null, "3", false)))).isEmpty();
    }

    @Test
    @DisplayName("el cero en medio, el error y su bigote a escala, y el eje cabe el mayor de EMP y |E| + U con aire")
    void escala() {
        Grafica grafica = CalibrationChart.of(List.of(
                punto("X1", "1.00", "0.31", "3", true),
                punto("X2", "-2.0", "2.1", "3", true))).orElseThrow();

        // Arriba 8, abajo 128: el cero en 68. |−2,0| + 2,1 = 4,1 supera el EMP de 3, así que el tope es
        // 4,1 × 1,15 = 4,715, y media altura —60— vale 4,715.
        assertThat(grafica.ceroY()).isCloseTo(68, within(1e-9));
        assertThat(grafica.puntos().get(0).y()).isCloseTo(68 - 1.00 / 4.715 * 60, within(1e-9));
        assertThat(grafica.puntos().get(1).y()).isCloseTo(68 + 2.0 / 4.715 * 60, within(1e-9));
        assertThat(grafica.puntos().get(1).arriba()).isCloseTo(68 - 0.1 / 4.715 * 60, within(1e-9));
        assertThat(grafica.puntos().get(1).abajo()).isCloseTo(68 + 4.1 / 4.715 * 60, within(1e-9));
        assertThat(grafica.leyenda()).isEqualTo("E ± U de cada punto · banda gris: ±EMP del punto");
    }

    @Test
    @DisplayName("una banda por punto con su propio EMP, y una marca por cada EMP distinto a cada lado del cero")
    void bandasPorPunto() {
        Grafica grafica = CalibrationChart.of(List.of(
                punto("X1", "0.1", "0.1", "0.5", true),
                punto("X2", "0.1", "0.1", "1.000000", true),
                punto("X3", "0.1", "0.1", "1", true))).orElseThrow();

        assertThat(grafica.bandas()).hasSize(3);
        assertThat(grafica.bandas().get(0).alto()).isLessThan(grafica.bandas().get(1).alto());
        assertThat(grafica.bandas().get(1).alto()).isCloseTo(grafica.bandas().get(2).alto(), within(1e-9));
        assertThat(grafica.marcas()).extracting(Marca::texto).containsExactly("0", "+0,5", "−0,5", "+1", "−1");
    }

    @Test
    @DisplayName("un punto sin resultado guarda su hueco y su banda, sin punto; uno no conforme va marcado")
    void sinResultadoYFuera() {
        Grafica grafica = CalibrationChart.of(List.of(
                punto("X1", null, null, "3", false),
                punto("X2", "4", "0.3", "3", false))).orElseThrow();

        assertThat(grafica.puntos().get(0).y()).isNull();
        assertThat(grafica.puntos().get(0).etiqueta()).isEqualTo("X1");
        assertThat(grafica.bandas()).hasSize(2);
        assertThat(grafica.puntos().get(1).fuera()).isTrue();
        assertThat(grafica.puntos().get(0).x()).isLessThan(grafica.puntos().get(1).x());
    }
}

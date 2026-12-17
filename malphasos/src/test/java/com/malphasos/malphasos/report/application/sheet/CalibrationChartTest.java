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

    @Test
    @DisplayName("la de siempre mide 300 de ancho, con el borde derecho en 294, y reparte los puntos entre 34 y 294")
    void trescientos() {
        Grafica grafica = CalibrationChart.of(List.of(
                punto("X1", "0.1", "0.1", "1", true),
                punto("X2", "0.1", "0.1", "1", true))).orElseThrow();

        assertThat(grafica.ancho()).isEqualTo(300);
        assertThat(grafica.derecha()).isEqualTo(294);
        // Hueco de (294 − 34) / 2 = 130: los puntos en 99 y 229, y las bandas de 130 × 0,62 = 80,6, topadas en 40.
        assertThat(grafica.puntos()).extracting(p -> p.x()).containsExactly(99.0, 229.0);
        assertThat(grafica.bandas().get(0).ancho()).isCloseTo(40, within(1e-9));
        assertThat(grafica.leyenda()).isEqualTo(CalibrationChart.LEYENDA);
        assertThat(grafica.descripcion()).isEqualTo(CalibrationChart.LEYENDA);
    }

    @Test
    @DisplayName("la estrecha de la repetibilidad en columnas mide 200, con el borde en 194 y la leyenda sin «del punto»")
    void doscientos() {
        List<Entrada> entradas = List.of(
                punto("X1", "0.1", "0.1", "1", true),
                punto("X2", "-0.2", "0.1", "1", true),
                punto("X3", "0", "0.1", "1", true));

        Grafica estrecha = CalibrationChart.of(entradas, Grafica.ANCHO_ESTRECHO).orElseThrow();
        Grafica ancha = CalibrationChart.of(entradas).orElseThrow();

        assertThat(estrecha.ancho()).isEqualTo(200);
        assertThat(estrecha.derecha()).isEqualTo(194);
        // Hueco de (194 − 34) / 3: los puntos en sus centros, y la banda a 0,62 del hueco.
        double hueco = 160.0 / 3;
        assertThat(estrecha.puntos()).extracting(p -> p.x())
                .containsExactly(34 + hueco * 0.5, 34 + hueco * 1.5, 34 + hueco * 2.5);
        assertThat(estrecha.bandas().get(0).ancho()).isCloseTo(hueco * 0.62, within(1e-9));
        assertThat(estrecha.leyenda()).isEqualTo("E ± U de cada punto · banda gris: ±EMP");
        assertThat(estrecha.descripcion()).isEqualTo("E ± U de cada punto · banda gris: ±EMP del punto");
        // La escala vertical no cambia con el ancho.
        assertThat(estrecha.ceroY()).isEqualTo(ancha.ceroY());
        assertThat(estrecha.puntos()).extracting(p -> p.y())
                .containsExactlyElementsOf(ancha.puntos().stream().map(p -> p.y()).toList());
        assertThat(estrecha.marcas()).isEqualTo(ancha.marcas());
    }

    @Test
    @DisplayName("con etiquetas que caben antes del eje, el eje sigue en 34 y la grafica no se mueve un pixel")
    void elEjeNoSeMueve() {
        for (String emp : List.of("3", "0.5", "100", "2.5", "10")) {
            Grafica grafica = CalibrationChart.of(List.of(
                    punto("X1", "0.01", "0.01", emp, true),
                    punto("X2", "0.01", "0.01", emp, true))).orElseThrow();

            assertThat(grafica.izquierda()).as("EMP %s", emp).isEqualTo(Grafica.IZQUIERDA);
            assertThat(grafica.puntos()).as("EMP %s", emp).extracting(p -> p.x()).containsExactly(99.0, 229.0);
        }
    }

    @Test
    @DisplayName("«+0,001» no cabe antes de 34: el eje se corre lo justo para que la etiqueta salga entera, con su"
            + " signo, y los puntos se reparten desde el")
    void elEjeCedeALaEtiquetaLarga() {
        Grafica grafica = CalibrationChart.of(List.of(
                punto("X1", "0.00009", "0.00032", "0.001", true),
                punto("X2", "0.00009", "0.00032", "0.001", true),
                punto("X3", "0.00009", "0.00032", "0.001", true)), Grafica.ANCHO_ESTRECHO).orElseThrow();

        // «+0,001»: + 8,3, cuatro cifras de 6,9 y la coma de 3,0 = 38,9; más los 5 hasta el eje, 43,9 → 44.
        assertThat(grafica.marcas()).extracting(Marca::texto).containsExactly("0", "+0,001", "−0,001");
        assertThat(grafica.izquierda()).isEqualTo(44);
        assertThat(grafica.izquierda() - Grafica.ANTES_DEL_EJE).isGreaterThanOrEqualTo(39);
        double hueco = (194.0 - 44) / 3;
        assertThat(grafica.puntos()).extracting(p -> p.x())
                .containsExactly(44 + hueco * 0.5, 44 + hueco * 1.5, 44 + hueco * 2.5);
        assertThat(grafica.bandas().get(0).x()).isCloseTo(44 + hueco * 0.5 - hueco * 0.62 / 2, within(1e-9));
    }

    @Test
    @DisplayName("la etiqueta mas larga es la que manda, sea de un EMP o de otro")
    void mandaLaMasLarga() {
        Grafica grafica = CalibrationChart.of(List.of(
                punto("X1", "0.1", "0.1", "1", true),
                punto("X2", "0.1", "0.1", "1250.5", true))).orElseThrow();

        // «−1250,5»: − 7,6, cinco cifras y la coma = 45,1; más 5 = 50,1 → 51.
        assertThat(grafica.izquierda()).isEqualTo(51);
    }

    @Test
    @DisplayName("la de 340 × 200 bajo los resultados de una repetibilidad con puntos libres: eje de 10 a 172, etiquetas en 192, bandas de hasta"
            + " 62 y la misma escala relativa; la de siempre sigue en 8, 128 y 144")
    void laAlta() {
        List<Entrada> entradas = List.of(
                punto("X1", "1.08", "0.31", "3", true),
                punto("X2", "1.10", "0.31", "3", true),
                punto("X3", "1.05", "0.32", "3", true));

        Grafica alta = CalibrationChart.of(entradas, Grafica.ANCHO_GRANDE, Grafica.Trazado.GRANDE).orElseThrow();
        Grafica baja = CalibrationChart.of(entradas).orElseThrow();

        assertThat(alta.ancho()).isEqualTo(340);
        assertThat(alta.derecha()).isEqualTo(334);
        assertThat(alta.trazado().alto()).isEqualTo(200);
        assertThat(alta.ceroY()).isCloseTo(91, within(1e-9));
        // Hueco de (334 − 34) / 3 = 100: puntos en 84, 184 y 284, y bandas de 62, como en la maqueta Gen-TH-2.
        assertThat(alta.puntos()).extracting(p -> p.x()).containsExactly(84.0, 184.0, 284.0);
        assertThat(alta.bandas().get(0).ancho()).isCloseTo(62, within(1e-9));
        // EMP 3 con aire de 1,15: la banda va de 91 − 81/1,15 a 91 + 81/1,15.
        assertThat(alta.bandas().get(0).y()).isCloseTo(91 - 81 / 1.15, within(1e-9));
        assertThat(alta.leyenda()).isEqualTo(CalibrationChart.LEYENDA);
        assertThat(baja.trazado()).isEqualTo(Grafica.Trazado.BAJO);
        assertThat(List.of(baja.trazado().arriba(), baja.trazado().abajo(), baja.trazado().etiqueta()))
                .containsExactly(8, 128, 144);
        assertThat(baja.ceroY()).isCloseTo(68, within(1e-9));
    }

    @Test
    @DisplayName("un EMP de quince cifras en la estrecha: el eje se topa en la mitad, y cada punto conserva su hueco y su"
            + " banda, dentro del lienzo")
    void elEjeTieneTope() {
        Grafica grafica = CalibrationChart.of(List.of(
                punto("X1", "1", "1", "123456789012345", true),
                punto("X2", "1", "1", "123456789012345", true),
                punto("X3", "1", "1", "123456789012345", true)), Grafica.ANCHO_ESTRECHO).orElseThrow();

        assertThat(grafica.izquierda()).isEqualTo(97);
        double hueco = (194.0 - 97) / 3;
        assertThat(grafica.puntos()).extracting(p -> p.x())
                .containsExactly(97 + hueco * 0.5, 97 + hueco * 1.5, 97 + hueco * 2.5);
        assertThat(grafica.bandas()).allSatisfy(b -> {
            assertThat(b.ancho()).isPositive();
            assertThat(b.x()).isGreaterThan(97);
            assertThat(b.x() + b.ancho()).isLessThan(194);
        });

        // Y cedida a 120, lo más estrecha que la deja el diseño de columnas: sin tope el eje caería en 117, más allá del
        // borde de 114, y el hueco de cada punto sería negativo.
        Grafica cedida = CalibrationChart.of(List.of(
                punto("X1", "1", "1", "123456789012345", true),
                punto("X2", "1", "1", "123456789012345", true)), 120).orElseThrow();
        assertThat(cedida.izquierda()).isEqualTo(57);
        assertThat(cedida.bandas()).allSatisfy(b -> assertThat(b.ancho()).isPositive());
        assertThat(cedida.puntos()).allSatisfy(p -> assertThat(p.x()).isBetween(57.0, 114.0));
    }
}

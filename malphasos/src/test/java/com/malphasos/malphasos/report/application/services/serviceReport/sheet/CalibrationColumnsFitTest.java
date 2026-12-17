package com.malphasos.malphasos.report.application.services.serviceReport.sheet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.malphasos.malphasos.report.application.model.CalibrationSheet.Columnas;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Fila;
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
    @DisplayName("en negrita, al menos lo medido en Gotenberg el 2026-12-16: la redonda se quedaba corta con un patrón"
            + " largo")
    void signosEnNegrita() {
        // Lo que Chromium dio en la fila del patrón, en negrita y con tabular-nums.
        assertThat(CalibrationColumnsFit.negrita("1013,25")).isGreaterThanOrEqualTo(46.750);
        assertThat(CalibrationColumnsFit.negrita("−10,25")).isGreaterThanOrEqualTo(40.094);
        assertThat(CalibrationColumnsFit.negrita("999,999999")).isGreaterThanOrEqualTo(68.281);
        assertThat(CalibrationColumnsFit.negrita("19,4")).isGreaterThanOrEqualTo(25.219);
        assertThat(CalibrationColumnsFit.negrita("X1")).isGreaterThanOrEqualTo(15.656);
        assertThat(CalibrationColumnsFit.negrita("Sí *")).isGreaterThanOrEqualTo(18.594);
        assertThat(CalibrationColumnsFit.negrita("No")).isGreaterThanOrEqualTo(16.406);
        assertThat(CalibrationColumnsFit.negrita("—")).isGreaterThanOrEqualTo(12.016);
        assertThat(CalibrationColumnsFit.negrita("±+")).isGreaterThanOrEqualTo(2 * 7.703);
        assertThat(CalibrationColumnsFit.negrita(null)).isZero();
        // La redonda no llegaba: es lo que obligó a medirlas aparte.
        assertThat(CalibrationColumnsFit.texto("1013,25")).isLessThan(46.750);
    }

    @Test
    @DisplayName("con la fila del patrón, un patrón más ancho que las lecturas cuenta en negrita")
    void patronEnNegrita() {
        Columnas angosta = new Columnas(List.of(new Columnas.Carga("X1", "1,5", null, "1,5", "+0,0", "0,0", "±0,1",
                "±3", "Sí", false, false)), List.of(new Columnas.FilaDeLectura(1, List.of("1,5"))), "Patrón");
        Columnas ancha = new Columnas(List.of(new Columnas.Carga("X1", "−1013,25", null, "1,5", "+0,0", "0,0",
                "±0,1", "±3", "Sí", false, false)), List.of(new Columnas.FilaDeLectura(1, List.of("1,5"))), "Patrón");

        assertThat(CalibrationColumnsFit.lecturasConReferencia(ancha)
                - CalibrationColumnsFit.lecturasConReferencia(angosta))
                .isCloseTo((CalibrationColumnsFit.negrita("−1013,25") - CalibrationColumnsFit.negrita("1,5"))
                        * CalibrationColumnsFit.HOLGURA, within(1e-9));
    }

    @Test
    @DisplayName("en una mezcla, el rótulo «nominal» bajo la referencia cuenta en su columna, con su letra de 10 px")
    void elRotuloDeLaMezcla() {
        Columnas sinRotulo = new Columnas(List.of(new Columnas.Carga("X1", "1", null, "1", "+0", "0", "±1", "±3",
                "Sí", false, false)), List.of(new Columnas.FilaDeLectura(1, List.of("1"))), "Referencia");
        Columnas conRotulo = new Columnas(List.of(new Columnas.Carga("X1", "1", "nominal", "1", "+0", "0", "±1", "±3",
                "Sí", false, false)), List.of(new Columnas.FilaDeLectura(1, List.of("1"))), "Referencia");

        // «nominal» es lo más ancho de la columna: a 10 px son 10/12 de lo que mediría a 12.
        assertThat(CalibrationColumnsFit.lecturasConReferencia(conRotulo)
                - CalibrationColumnsFit.lecturasConReferencia(sinRotulo))
                .isCloseTo((CalibrationColumnsFit.texto("nominal") * 10 / 12 - CalibrationColumnsFit.negrita("X1"))
                        * CalibrationColumnsFit.HOLGURA, within(1e-9));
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

    /** Cinco puntos de una exactitud con esos textos, todos iguales, y la posición o el punto de cada uno. */
    private static List<Fila> filas(String punto, String valor, String error, String u, String emp) {
        List<Fila> filas = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            filas.add(new Fila(punto, valor, null, valor, List.of(), "—", error, "—", u, emp, "Sí", false, false));
        }

        return filas;
    }

    @Test
    @DisplayName("una palabra, letra a letra, al menos lo que mide en Archivo a 12 px, y menos que como una mayúscula"
            + " ancha cada letra")
    void palabras() {
        // Lo medido en Gotenberg el 2026-12-16, letra a letra: i 2,70, z 5,98, q 6,81, u 6,75, e 6,58, r 3,98…
        assertThat(CalibrationColumnsFit.palabra("izquierda")).isGreaterThanOrEqualTo(48.86)
                .isLessThan(CalibrationColumnsFit.texto("izquierda"));
        assertThat(CalibrationColumnsFit.palabra("m")).isGreaterThanOrEqualTo(10.33);
        assertThat(CalibrationColumnsFit.palabra("w")).isGreaterThanOrEqualTo(8.69);
        assertThat(CalibrationColumnsFit.palabra("M")).isGreaterThanOrEqualTo(10.17);
        assertThat(CalibrationColumnsFit.palabra("W")).isGreaterThanOrEqualTo(11.09);
        assertThat(CalibrationColumnsFit.palabra("G")).isGreaterThanOrEqualTo(9.56);
        assertThat(CalibrationColumnsFit.palabra("r")).isGreaterThanOrEqualTo(3.98);
        assertThat(CalibrationColumnsFit.palabra("Atrás,")).isGreaterThanOrEqualTo(8.19 + 3.58 + 3.98 + 6.55 + 6.13
                + 3.33);
    }

    @Test
    @DisplayName("la exactitud cabe junto a la gráfica de 300 mientras su tabla no pasa de 400: con 0,0001 g hasta 200 g"
            + " sí, con 0,00001 g no")
    void juntoALaGrafica() {
        List<Fila> cuatro = filas("X1", "200,0000", "+0,00010", "±0,00026", "±0,001");
        List<Fila> cinco = filas("X1", "220,00000", "+0,000030", "±0,000031", "±0,0001");

        assertThat(CalibrationColumnsFit.cabeJuntoALaGrafica(cuatro, "Punto", "Nominal")).isTrue();
        assertThat(CalibrationColumnsFit.cabeJuntoALaGrafica(cinco, "Punto", "Nominal")).isFalse();
        for (List<Fila> filas : List.of(cuatro, cinco)) {
            assertThat(CalibrationColumnsFit.cabeJuntoALaGrafica(filas, "Punto", "Nominal")).isEqualTo(
                    CalibrationColumnsFit.tabla(filas, "Punto", "Nominal") <= CalibrationColumnsFit.JUNTO_A_LA_GRAFICA);
        }
        assertThat(CalibrationColumnsFit.JUNTO_A_LA_GRAFICA).isEqualTo(400);
    }

    @Test
    @DisplayName("las posiciones caben junto al plato mientras la marca y su tabla no pasan de 500: de la posición cuenta"
            + " la palabra más larga, que es donde se parte")
    void juntoAlPlato() {
        List<Fila> cinco = filas("Adelante, izquierda", "100,00000", "+0,000030", "±0,000031", "±0,0001");
        List<Fila> seis = filas("Adelante, izquierda", "1000,000000", "+0,0000030", "±0,0000031", "±0,00001");

        assertThat(CalibrationColumnsFit.cabeJuntoAlPlato(cinco, "Posición", "Carga")).isTrue();
        assertThat(CalibrationColumnsFit.cabeJuntoAlPlato(seis, "Posición", "Carga")).isFalse();
        for (List<Fila> filas : List.of(cinco, seis)) {
            assertThat(CalibrationColumnsFit.cabeJuntoAlPlato(filas, "Posición", "Carga")).isEqualTo(
                    CalibrationColumnsFit.MARCA + CalibrationColumnsFit.tabla(filas, "Posición", "Carga")
                            <= CalibrationColumnsFit.JUNTO_AL_PLATO);
        }
        assertThat(CalibrationColumnsFit.JUNTO_AL_PLATO).isEqualTo(500);
        // Un nombre de dos palabras no cuenta entero: lo mismo que su palabra más larga, «Adelante,».
        assertThat(CalibrationColumnsFit.tabla(cinco, "Posición", "Carga")).isEqualTo(CalibrationColumnsFit.tabla(
                filas("Adelante,", "100,00000", "+0,000030", "±0,000031", "±0,0001"), "Posición", "Carga"));
    }

    @Test
    @DisplayName("con nombres de posición cortos manda la cabecera: «Posición» mide 50 y «Carga» 34,6, como en Gotenberg")
    void lasCabecerasCuentan() {
        List<Fila> cortas = filas("1", "1", "+0", "±1", "±3");

        double conCabeceras = CalibrationColumnsFit.tabla(cortas, "Posición", "Carga");
        double sinCabeceras = CalibrationColumnsFit.tabla(cortas, "", "");

        assertThat(conCabeceras - sinCabeceras).isCloseTo(
                (50.0 - CalibrationColumnsFit.palabra("1") + 34.6 - CalibrationColumnsFit.texto("1"))
                        * CalibrationColumnsFit.HOLGURA_DE_LAS_TABLAS, within(1e-9));
    }
}

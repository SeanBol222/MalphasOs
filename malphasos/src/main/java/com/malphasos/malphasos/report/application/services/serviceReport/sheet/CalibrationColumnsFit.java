package com.malphasos.malphasos.report.application.services.serviceReport.sheet;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import java.util.List;
import java.util.stream.Stream;

/**
 * Si la repetibilidad en columnas de una balanza cabe a lo ancho de la hoja (lote B, revisión del 2026-12-15), y lo
 * mismo con el patrón en cada toma ({@link #cabe(CalibrationSheet.Tomas)}).
 *
 * <p>En la plantilla la tabla de lecturas mide lo que su contenido pide, con 210 como mínimo —lo de la maqueta—; los
 * resultados, lo que piden o más; y la gráfica cede su ancho, de 200 hacia abajo, cuando los dos no caben con ella.
 * Una resolución de 0,0001 g cerca de 200 g pide 221 en las lecturas y 257 en los resultados: cabe con la gráfica
 * entera. Lo que no cabe ni con la gráfica en {@link #GRAFICA_MINIMA} sale en renglones, como en cualquier equipo.
 *
 * <p>El servidor no mide: estima con el ancho de cada signo de Archivo a 12 px, medido en el Chromium de Gotenberg el
 * 2026-12-15 (cifras 6,82; coma 2,99; ± y − 7,50; + 8,25), redondeado hacia arriba y con un 5 % de holgura, y cuenta
 * el relleno de todas las columnas aunque la última no lo lleve. Equivocarse hacia los renglones solo cambia el
 * diseño; hacia las columnas montaría una tabla sobre otra.
 */
public final class CalibrationColumnsFit {

    /** El cuerpo de la hoja: la carta de 816 menos 48 a cada lado. */
    static final double ANCHO_UTIL = 720;

    /** Entre las tablas y entre los resultados y la gráfica, como en la maqueta. */
    static final double HUECO = 20;

    /** La tabla de lecturas no baja de la de la maqueta. */
    static final double LECTURAS_MINIMA = 210;

    /** Lo menos que se deja a la gráfica antes de pasar a renglones: tres puntos aún se leen. */
    static final double GRAFICA_MINIMA = 120;

    /** «Lectura» en negrita con su relleno, medido en Gotenberg: 52,7. */
    static final double PRIMERA_DE_LECTURAS = 53;

    /** «Resultado» y «Conforme» en negrita con su relleno, medido en Gotenberg: 69,9. */
    static final double PRIMERA_DE_RESULTADOS = 70;

    static final double RELLENO = 8;

    /** Con el patrón en cada toma, la tabla de las tomas no baja de la de la maqueta Gen-TH-2. */
    static final double TOMAS_MINIMA = 360;

    /** Lo que separa un punto del anterior en la tabla de las tomas, antes de la columna del patrón. */
    static final double ENTRE_PUNTOS = 12;

    /** «Patrón» y «Equipo» bajo cada punto, en redonda, medidos en Gotenberg el 2026-12-15: 35,44 y 38,03. */
    static final double PATRON = 35.5;

    static final double EQUIPO = 38.1;

    /** «Nominal » antes del valor, en redonda: «Nominal 20,0» mide 70,97 y su valor 23,45. */
    static final double NOMINAL = 48;

    /** «Media del equipo» con su relleno, la más larga de la primera columna de los resultados: 90,36 + 8. */
    static final double PRIMERA_DE_TOMAS = 99;

    static final double HOLGURA = 1.05;

    private CalibrationColumnsFit() {
    }

    /** Si las dos tablas caben al lado de una gráfica de al menos {@link #GRAFICA_MINIMA}. */
    public static boolean cabe(CalibrationSheet.Columnas columnas) {
        return Math.max(LECTURAS_MINIMA, lecturas(columnas)) + resultados(columnas) + 2 * HUECO + GRAFICA_MINIMA
                <= ANCHO_UTIL;
    }

    /** El ancho estimado de la tabla de lecturas, con su holgura: nunca menos que el que Gotenberg le da. */
    public static double lecturas(CalibrationSheet.Columnas columnas) {
        double ancho = PRIMERA_DE_LECTURAS;
        for (int i = 0; i < columnas.cargas().size(); i++) {
            int indice = i;
            ancho += RELLENO + Math.max(cabecera(columnas.cargas().get(i)), columnas.lecturas().stream()
                    .mapToDouble(fila -> texto(fila.valores().get(indice))).max().orElse(0));
        }

        return ancho * HOLGURA;
    }

    /** El ancho estimado de la tabla de resultados, con su holgura: nunca menos que el que Gotenberg le da. */
    public static double resultados(CalibrationSheet.Columnas columnas) {
        double ancho = PRIMERA_DE_RESULTADOS;
        for (CalibrationSheet.Columnas.Carga carga : columnas.cargas()) {
            ancho += RELLENO + Math.max(cabecera(carga), Stream.of(carga.media(), carga.error(), carga.desviacion(),
                            carga.incertidumbre(), carga.emp(), carga.conforme() + (carga.marcado() ? " *" : ""))
                    .mapToDouble(CalibrationColumnsFit::texto).max().orElse(0));
        }

        return ancho * HOLGURA;
    }

    /**
     * Si las tomas y sus resultados caben a lo ancho: la tabla de las tomas, de {@link #TOMAS_MINIMA} o lo que pida, y
     * los resultados al lado. La gráfica va bajo los resultados y se encoge con ellos, así que no cuenta. Lo que no cabe
     * sale en renglones.
     */
    public static boolean cabe(CalibrationSheet.Tomas tomas) {
        return Math.max(TOMAS_MINIMA, lecturas(tomas)) + HUECO + resultados(tomas) <= ANCHO_UTIL;
    }

    /** El ancho estimado de la tabla de las tomas, con su holgura. */
    public static double lecturas(CalibrationSheet.Tomas tomas) {
        double ancho = PRIMERA_DE_LECTURAS;
        for (int i = 0; i < tomas.puntos().size(); i++) {
            int indice = i;
            CalibrationSheet.Tomas.PuntoDeTomas punto = tomas.puntos().get(i);
            double equipo = tomas.tomas().stream()
                    .mapToDouble(toma -> texto(toma.lecturas().get(indice).equipo())).max().orElse(0);
            if (punto.conPatron()) {
                double patron = tomas.tomas().stream()
                        .mapToDouble(toma -> texto(toma.lecturas().get(indice).patron())).max().orElse(0);
                ancho += ENTRE_PUNTOS + RELLENO + Math.max(PATRON, patron) + RELLENO + Math.max(EQUIPO, equipo);
            } else {
                ancho += ENTRE_PUNTOS + RELLENO + Math.max(nominal(punto.nominal()), equipo);
            }
        }

        return ancho * HOLGURA;
    }

    /** El ancho estimado de la tabla de resultados de las tomas, con su holgura. */
    public static double resultados(CalibrationSheet.Tomas tomas) {
        double ancho = PRIMERA_DE_TOMAS;
        for (CalibrationSheet.Tomas.PuntoDeTomas punto : tomas.puntos()) {
            ancho += RELLENO + Stream.of(punto.etiqueta(), punto.mediaPatron(), punto.media(), punto.error(),
                            punto.desviacion(), punto.incertidumbre(), punto.emp(),
                            punto.conforme() + (punto.marcado() ? " *" : ""))
                    .mapToDouble(CalibrationColumnsFit::texto).max().orElse(0);
        }

        return ancho * HOLGURA;
    }

    /** «Nominal 20,0»: la palabra medida y el valor signo a signo. */
    private static double nominal(String texto) {
        return texto == null ? 0 : NOMINAL + texto(texto.substring(Math.min(texto.length(), "Nominal ".length())));
    }

    private static double cabecera(CalibrationSheet.Columnas.Carga carga) {
        return List.of(carga.etiqueta(), carga.referencia(), carga.tipoReferencia() == null ? "" : carga.tipoReferencia())
                .stream().mapToDouble(CalibrationColumnsFit::texto).max().orElse(0);
    }

    /** El ancho de un texto a 12 px, signo a signo, hacia arriba. */
    static double texto(String texto) {
        if (texto == null) {
            return 0;
        }
        double ancho = 0;
        for (int i = 0; i < texto.length(); i++) {
            char signo = texto.charAt(i);
            ancho += Character.isDigit(signo) ? 6.9
                    : signo == ',' || signo == '.' || signo == ' ' ? 3.0
                    : signo == '±' || signo == '−' || signo == '-' ? 7.6
                    : signo == '+' ? 8.3
                    : signo == '—' ? 12.1
                    // Letras y lo demás: lo de una mayúscula ancha, para no quedarse corto.
                    : 8.5;
        }

        return ancho;
    }
}

package com.malphasos.malphasos.report.application.services.serviceReport.sheet;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import java.util.List;
import java.util.stream.Stream;

/**
 * Si la repetibilidad en columnas de una balanza cabe a lo ancho de la hoja (lote B, revisión del 2026-12-15), y lo
 * mismo con algún punto libre y la fila del patrón ({@link #cabeConReferencia}, 2026-12-16); y, con números largos
 * (2026-12-16), si la tabla de la exactitud cabe junto a su gráfica ({@link #cabeJuntoALaGrafica}) y la de las posiciones junto al plato
 * ({@link #cabeJuntoAlPlato}).
 *
 * <p>En la plantilla la tabla de lecturas mide lo que su contenido pide, con 210 como mínimo —lo de la maqueta—; los
 * resultados, lo que piden o más; y la gráfica cede su ancho, de 200 hacia abajo, cuando los dos no caben con ella.
 * Una resolución de 0,0001 g cerca de 200 g pide 221 en las lecturas y 257 en los resultados: cabe con la gráfica
 * entera. Lo que no cabe ni con la gráfica en {@link #GRAFICA_MINIMA} se apila desde el 2026-12-16 —las lecturas y la
 * gráfica arriba, los resultados debajo—; antes salía en renglones, que piden aún más.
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

    static final double HOLGURA = 1.05;

    /** Con algún punto libre, la tabla de lecturas no baja de la de las maquetas Gen-TH-2 y Gen-TH-3. */
    static final double LECTURAS_CON_REFERENCIA_MINIMA = 360;

    /** Lo que la primera columna de esa tabla lleva a sus lados: 6 a la izquierda y 8 a la derecha. */
    static final double RELLENO_DE_LA_PRIMERA = 14;

    /** Lo que la última lleva a su derecha. */
    static final double RELLENO_DE_LA_ULTIMA = 6;

    /** «Media del equipo» con su relleno, la más larga de la primera columna de esos resultados: 90,36 + 8. */
    static final double PRIMERA_DE_RESULTADOS_CON_REFERENCIA = 99;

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
     * Si la repetibilidad con algún punto libre cabe a lo ancho (2026-12-16, maquetas Gen-TH-2 y Gen-TH-3): las
     * lecturas, con la fila de la referencia, de {@link #LECTURAS_CON_REFERENCIA_MINIMA} o lo que pidan, y los
     * resultados al lado. La gráfica va bajo los resultados y se encoge con ellos, así que no cuenta. Lo que no cabe se
     * apila, como los números largos.
     */
    public static boolean cabeConReferencia(CalibrationSheet.Columnas columnas) {
        return Math.max(LECTURAS_CON_REFERENCIA_MINIMA, lecturasConReferencia(columnas)) + HUECO
                + resultadosConReferencia(columnas) <= ANCHO_UTIL;
    }

    /**
     * El ancho estimado de la tabla de lecturas con la fila de la referencia, con su holgura: la primera columna con la
     * palabra más ancha de las suyas en negrita, y cada punto con lo más ancho de su cabecera y de su referencia —las
     * dos en negrita ({@link #negrita}), y «nominal» o «patrón» debajo a 10 px— y de sus lecturas, en redonda.
     */
    public static double lecturasConReferencia(CalibrationSheet.Columnas columnas) {
        double ancho = RELLENO_DE_LA_PRIMERA + Math.max(medido("Lectura"), Math.max(medido(columnas.referencia()),
                columnas.lecturas().stream().mapToDouble(fila -> texto(String.valueOf(fila.numero()))).max()
                        .orElse(0)))
                + RELLENO_DE_LA_ULTIMA;
        for (int i = 0; i < columnas.cargas().size(); i++) {
            int indice = i;
            CalibrationSheet.Columnas.Carga carga = columnas.cargas().get(i);
            ancho += RELLENO + Math.max(Math.max(negrita(carga.etiqueta()), negrita(carga.referencia())),
                    Math.max(texto(carga.tipoReferencia()) * TIPO, columnas.lecturas().stream()
                            .mapToDouble(fila -> texto(fila.valores().get(indice))).max().orElse(0)));
        }

        return ancho * HOLGURA;
    }

    /**
     * El ancho estimado de sus resultados, con su holgura: «Media del equipo» y lo más ancho de cada punto, con su
     * cabecera y su «Sí» o «No» en negrita.
     */
    public static double resultadosConReferencia(CalibrationSheet.Columnas columnas) {
        double ancho = PRIMERA_DE_RESULTADOS_CON_REFERENCIA;
        for (CalibrationSheet.Columnas.Carga carga : columnas.cargas()) {
            ancho += RELLENO + Math.max(Math.max(negrita(carga.etiqueta()),
                            negrita(carga.conforme() + (carga.marcado() ? " *" : ""))),
                    Stream.of(carga.media(), carga.error(), carga.desviacion(), carga.incertidumbre(), carga.emp())
                            .mapToDouble(CalibrationColumnsFit::texto).max().orElse(0));
        }

        return ancho * HOLGURA;
    }

    /** El sitio de la tabla de una exactitud junto a la gráfica de 300: 720 − 20 − 300. */
    static final double JUNTO_A_LA_GRAFICA = ANCHO_UTIL - HUECO - CalibrationSheet.Grafica.ANCHO;

    /** El plato visto desde arriba, a la izquierda de su tabla. */
    static final double PLATO = 200;

    /** El sitio de la tabla de las posiciones junto al plato: 720 − 200 − 20. */
    static final double JUNTO_AL_PLATO = ANCHO_UTIL - PLATO - HUECO;

    /** La columna del número de la marca, con su relleno: la celda mide 34 en la plantilla. */
    static final double MARCA = 34;

    /**
     * La holgura de las tablas de la exactitud y de las posiciones, menor que la de las columnas: con las cabeceras
     * medidas y cada signo hacia arriba la estimación ya queda por encima de lo que Chromium pide, y con un 5 % la
     * exactitud de una balanza analítica de 0,0001 g hasta 200 g, que cabe por 9 px, se iría al diseño de los números
     * largos sin necesitarlo.
     */
    static final double HOLGURA_DE_LAS_TABLAS = 1.01;

    /**
     * Si la tabla de una prueba sin repetibilidad cabe junto a la gráfica de 300, en sus 400 (2026-12-16): lo que no
     * cabe se imprime con la gráfica de 220 y menos relleno. Cuenta lo más ancho de cada columna —la cabecera medida o
     * sus textos signo a signo—, de la primera solo la palabra más larga, que es donde Chromium parte, y el relleno de
     * todas. Equivocarse hacia los números largos solo estrecha la gráfica; hacia el diseño de siempre, la tabla
     * pisaría la gráfica.
     */
    public static boolean cabeJuntoALaGrafica(
            List<CalibrationSheet.Fila> filas, String columnaPunto, String columnaReferencia) {
        return tabla(filas, columnaPunto, columnaReferencia) <= JUNTO_A_LA_GRAFICA;
    }

    /**
     * Si la tabla de las posiciones cabe junto al plato, en sus 500 (2026-12-16): la misma cuenta, más la columna del
     * número de la marca. Lo que no cabe se imprime con menos relleno; el plato no cambia.
     */
    public static boolean cabeJuntoAlPlato(
            List<CalibrationSheet.Fila> filas, String columnaPunto, String columnaReferencia) {
        return MARCA + tabla(filas, columnaPunto, columnaReferencia) <= JUNTO_AL_PLATO;
    }

    /**
     * El ancho estimado de la tabla de una prueba sin repetibilidad, sin la columna de la marca del plato, con su
     * holgura: nunca menos que lo que Gotenberg le da a su contenido.
     */
    public static double tabla(List<CalibrationSheet.Fila> filas, String columnaPunto, String columnaReferencia) {
        double referencia = Math.max(medido(columnaReferencia), filas.stream()
                .mapToDouble(f -> Math.max(texto(f.referencia()), texto(f.tipoReferencia()) * TIPO))
                .max().orElse(0));
        double ancho = Math.max(medido(columnaPunto),
                        filas.stream().mapToDouble(f -> palabraMasLarga(f.punto())).max().orElse(0))
                + referencia
                + maximo("Lectura", filas, CalibrationSheet.Fila::lectura)
                + maximo("E", filas, CalibrationSheet.Fila::error)
                + maximo("U", filas, CalibrationSheet.Fila::incertidumbre)
                + maximo("EMP", filas, CalibrationSheet.Fila::emp)
                + maximo("Conforme", filas, f -> f.conforme() + (f.marcado() ? " *" : ""))
                // El relleno a la derecha de seis columnas, y el de la izquierda de «Conforme».
                + 7 * RELLENO;

        return ancho * HOLGURA_DE_LAS_TABLAS;
    }

    /** «nominal» o «patrón» bajo la referencia va a 10 px: lo que su texto a 12 por 10 / 12. */
    private static final double TIPO = 10.0 / 12;

    /** Lo que mide la palabra más larga de un texto que se parte entre palabras: el nombre de una posición. */
    private static double palabraMasLarga(String texto) {
        if (texto == null) {
            return 0;
        }

        return java.util.Arrays.stream(texto.split("\\s+")).mapToDouble(CalibrationColumnsFit::palabra).max().orElse(0);
    }

    /**
     * Una palabra a 12 px, letra a letra y hacia arriba, con lo medido en Gotenberg el 2026-12-16: en redonda, las
     * minúsculas miden de 2,70 a 6,84 —salvo la m, 10,33, y la w, 8,69— y las mayúsculas hasta 9,56 —salvo la M, 10,17,
     * y la W, 11,09—; f, i, j, l, r y t, 3,98 como mucho. Contar cada letra como una mayúscula ancha, como
     * {@link #texto(String)}, daba «izquierda» por 76 cuando mide 49, y mandaba al diseño estrecho posiciones que caben.
     */
    static double palabra(String palabra) {
        double ancho = 0;
        for (int i = 0; i < palabra.length(); i++) {
            char signo = palabra.charAt(i);
            ancho += signo == 'm' || signo == 'M' || signo == 'W' ? 11.1
                    : signo == 'w' ? 8.7
                    : "fijlrtí".indexOf(signo) >= 0 ? 4.1
                    : Character.isLowerCase(signo) ? 6.9
                    : Character.isUpperCase(signo) ? 9.6
                    : signo == ',' || signo == '.' ? 3.4
                    : texto(String.valueOf(signo));
        }

        return ancho;
    }

    /**
     * Las cabeceras de la tabla de la exactitud y de las posiciones, en negrita, medidas en Gotenberg el 2026-12-15 y
     * el 2026-12-16: la letra estimada signo a signo las da por mucho más anchas.
     */
    private static final java.util.Map<String, Double> CABECERAS = java.util.Map.ofEntries(
            java.util.Map.entry("Punto", 34.1), java.util.Map.entry("Referencia", 62.2),
            java.util.Map.entry("Nominal", 47.8), java.util.Map.entry("Patrón", 38.2), java.util.Map.entry("E", 8.3),
            java.util.Map.entry("U", 9.0), java.util.Map.entry("EMP", 26.9),
            java.util.Map.entry("Lectura", 43.8), java.util.Map.entry("Conforme", 56.9),
            java.util.Map.entry("Carga", 34.6), java.util.Map.entry("Posición", 50.0));

    private static double maximo(String cabecera, List<CalibrationSheet.Fila> filas,
            java.util.function.Function<CalibrationSheet.Fila, String> texto) {
        return Math.max(medido(cabecera),
                filas.stream().mapToDouble(f -> medido(texto.apply(f))).max().orElse(0));
    }

    /** Lo medido si es una cabecera conocida; si no, signo a signo. */
    private static double medido(String texto) {
        return texto != null && CABECERAS.containsKey(texto) ? CABECERAS.get(texto) : texto(texto);
    }

    private static double cabecera(CalibrationSheet.Columnas.Carga carga) {
        return List.of(carga.etiqueta(), carga.referencia(), carga.tipoReferencia() == null ? "" : carga.tipoReferencia())
                .stream().mapToDouble(CalibrationColumnsFit::texto).max().orElse(0);
    }

    /**
     * El ancho de un texto en negrita a 12 px, signo a signo y hacia arriba, con lo medido en Gotenberg el 2026-12-16:
     * en negrita las cifras miden 7,19 —6,83 en redonda—, la coma y el punto 3,69, y «−», «+» y «±» 7,70, de modo que
     * {@link #texto} se quedaba corto con un patrón como «1013,25», que mide 46,75. «X1» mide 15,66 y «—» 12,02; las
     * letras, como en {@link #texto}, a lo de una mayúscula ancha.
     */
    static double negrita(String texto) {
        if (texto == null) {
            return 0;
        }
        double ancho = 0;
        for (int i = 0; i < texto.length(); i++) {
            char signo = texto.charAt(i);
            ancho += Character.isDigit(signo) ? 7.2
                    : signo == ',' || signo == '.' ? 3.7
                    : signo == '±' || signo == '−' || signo == '-' ? 7.8
                    // «+», y las letras, ya van de sobra en texto(): 8,3 frente a 7,70.
                    : texto(String.valueOf(signo));
        }

        return ancho;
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

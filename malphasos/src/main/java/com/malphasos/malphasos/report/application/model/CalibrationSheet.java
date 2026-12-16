package com.malphasos.malphasos.report.application.model;

import java.util.List;
import java.util.UUID;

/**
 * El informe de calibración de un reporte listo para imprimirse (2026-12-11, maqueta aprobada por el usuario ese día):
 * cada dato ya dicho como lo dice el papel. Lo compone {@code CalibrationSheetComposer} desde el documento del
 * reporte y lo que la calibración dice —congelado en uno cerrado, en vivo en un borrador— y lo pinta la plantilla
 * {@code informe-calibracion.html}. <b>Reemplaza al informe técnico</b> en todo reporte cuyo documento lleva la
 * plantilla de calibración.
 *
 * <p>Tres partes, cada una en hoja nueva: la portada, una por parámetro y el cierre con las firmas. Ningún número de
 * aquí se calculó al componer: los resultados son el texto impreso que dio la calibración, con la coma y el signo
 * puestos.
 *
 * @param aclaracion la aclaración de calibración de la empresa; nula mientras no la haya, y entonces no sale
 * @param reproduccion la frase contra la reproducción parcial, con el nombre de la empresa
 */
public record CalibrationSheet(
        boolean borrador,
        String numero,
        String numeroOrden,
        String empresa,
        String logo,
        ReportSheet.LineaDelEquipo lineaDelEquipo,
        UUID idReporte,
        Estado estado,
        ReportSheet.Cliente cliente,
        Equipo equipo,
        List<ReportSheet.FilaDeIngreso> ingreso,
        String metodo,
        Condiciones condiciones,
        List<Patron> trazabilidad,
        List<String> notasTrazabilidad,
        List<Parametro> parametros,
        Resumen resumen,
        Incertidumbre incertidumbre,
        Conformidad conformidad,
        List<ReportSheet.Parte> relato,
        String observaciones,
        String aclaracion,
        String reproduccion,
        ReportSheet.Firmas firmas,
        String pie,
        String hojaDeVida) implements PrintableReport {

    public CalibrationSheet {
        ingreso = List.copyOf(ingreso);
        trazabilidad = List.copyOf(trazabilidad);
        notasTrazabilidad = List.copyOf(notasTrazabilidad);
        parametros = List.copyOf(parametros);
        relato = List.copyOf(relato);
    }

    /**
     * La fila de estado de la portada, y la del cierre.
     *
     * @param conformes «16 de 16», o «Sin lecturas» si no hay ningún punto calculado
     * @param marcados «7 con *», o nulo si ninguno lleva asterisco
     */
    public record Estado(String resultado, String fecha, String proxima, String conformes, String marcados) {
    }

    /** El equipo como lo dice la portada: sin tecnología ni uso, con la serie y el rango del modelo. */
    public record Equipo(
            String marcaModelo, String placa, String uuid, String area, String serie, String riesgo,
            String alimentacion, String rango) {
    }

    /** Las condiciones ambientales, ya escritas: «19,7 °C → 19,9 °C». */
    public record Condiciones(String temperatura, String humedad, String presion) {
    }

    /**
     * Un patrón de la trazabilidad, una vez aunque se usara en dos parámetros: en qué parámetros y con qué U.
     *
     * @param decide si es el que decide la incertidumbre de un parámetro con más de un patrón: va con ‡
     */
    public record Patron(
            String nombre, boolean decide, String detalle, String certificado, String calibrado, String vence,
            String calibrador, List<String> parametros, List<String> incertidumbres) {

        public Patron {
            parametros = List.copyOf(parametros);
            incertidumbres = List.copyOf(incertidumbres);
        }
    }

    /**
     * Una parte por parámetro: su título, lo que se sabe de él y sus pruebas.
     *
     * @param aviso nulo salvo en un borrador con lecturas de una plantilla que ya no existe
     */
    public record Parametro(int numero, String nombre, String meta, String aviso, List<Prueba> pruebas) {

        public Parametro {
            pruebas = List.copyOf(pruebas);
        }
    }

    /**
     * Una prueba: su tabla, su nota y su gráfica.
     *
     * @param repetibilidad si sus puntos llevan varias lecturas: la tabla las pone en una rejilla
     * @param columnaPunto «Punto», o «Posición» en la prueba de posiciones
     * @param columnaReferencia «Nominal», «Patrón», «Referencia» si se mezclan, o «Carga» en las posiciones
     * @param columnaLecturas «Lecturas del equipo, de la 1 a la 10»; nula fuera de la repetibilidad
     * @param columnasLectura cuántas lecturas por línea de la rejilla, diez como mucho
     * @param grafica nula si ningún punto tiene resultado, y en una prueba con {@code plato}
     * @param plato el plato visto desde arriba con cada posición en su sitio, en lugar de la gráfica: solo en las
     *     posiciones de una balanza cuyas posiciones se dejan situar (lote B); nulo en el resto. Con él, el punto de
     *     cada fila es solo el nombre de la posición, y su número es el de la marca del dibujo
     * @param columnas la repetibilidad de una balanza con pocas cargas, con las lecturas en columnas, una por carga
     *     (lote B); nula en el resto, y nunca a la vez que {@code plato}. Con ella {@code filas} se sigue llenando, y
     *     la gráfica es la estrecha
     * @param tomas la repetibilidad con el patrón leído en cada toma, en una calibración de balanzas o de termometría
     *     con pocos puntos (2026-12-15): las lecturas del patrón y del equipo a la izquierda, los resultados y la
     *     gráfica de 340 × 200 a la derecha. Nula en el resto, y nunca a la vez que {@code plato} o {@code columnas}.
     *     Con ella {@code filas} se sigue llenando
     * @param largos si sus números no caben en el diseño de siempre de una balanza o de termometría (2026-12-16,
     *     maqueta {@code Gen-Balanza-2-Largos}): la exactitud con la gráfica de {@link Grafica#ANCHO_LARGOS} y menos
     *     relleno, las posiciones del plato con menos relleno, y la repetibilidad en columnas apilada —las lecturas y
     *     la gráfica de 300 arriba, los resultados debajo con una fila por punto—. Lo decide
     *     {@code CalibrationColumnsFit}; la letra sigue en 12 px y ningún texto cambia. Nunca con {@code tomas}, ni en
     *     una repetibilidad sin {@code columnas}
     */
    public record Prueba(
            String nombre,
            String descripcion,
            boolean repetibilidad,
            String columnaPunto,
            String columnaReferencia,
            String columnaLecturas,
            int columnasLectura,
            List<Fila> filas,
            Nota nota,
            Grafica grafica,
            Plato plato,
            Columnas columnas,
            Tomas tomas,
            boolean largos) {

        public Prueba {
            filas = List.copyOf(filas);
            if ((plato != null ? 1 : 0) + (columnas != null ? 1 : 0) + (tomas != null ? 1 : 0) > 1) {
                throw new IllegalArgumentException("Una prueba lleva el plato, las columnas o las tomas, solo uno");
            }
            if (largos && (tomas != null || (repetibilidad && columnas == null))) {
                throw new IllegalArgumentException(
                        "Los números largos van en columnas, nunca en las tomas ni en renglones");
            }
        }

        /** Con los números que caben: la forma de toda prueba antes de los números largos. */
        public Prueba(
                String nombre,
                String descripcion,
                boolean repetibilidad,
                String columnaPunto,
                String columnaReferencia,
                String columnaLecturas,
                int columnasLectura,
                List<Fila> filas,
                Nota nota,
                Grafica grafica,
                Plato plato,
                Columnas columnas,
                Tomas tomas) {
            this(nombre, descripcion, repetibilidad, columnaPunto, columnaReferencia, columnaLecturas,
                    columnasLectura, filas, nota, grafica, plato, columnas, tomas, false);
        }

        /** Sin tomas: la forma de toda prueba antes del patrón en cada toma. */
        public Prueba(
                String nombre,
                String descripcion,
                boolean repetibilidad,
                String columnaPunto,
                String columnaReferencia,
                String columnaLecturas,
                int columnasLectura,
                List<Fila> filas,
                Nota nota,
                Grafica grafica,
                Plato plato,
                Columnas columnas) {
            this(nombre, descripcion, repetibilidad, columnaPunto, columnaReferencia, columnaLecturas,
                    columnasLectura, filas, nota, grafica, plato, columnas, null);
        }
    }

    /**
     * La repetibilidad con el patrón leído en cada toma (2026-12-15, maquetas {@code Gen-TH-2} y {@code Gen-TH-3}): a
     * la izquierda una fila por toma con la lectura del patrón y la del equipo de cada punto; a la derecha los
     * resultados de cada punto, su nota y la gráfica de 340 × 200. Cada resultado es el texto de la fila de ese punto en
     * {@link Prueba#filas()}: no se calcula ni se redondea nada aquí.
     *
     * @param puntos los puntos de la prueba, en su orden
     * @param tomas una por toma, tantas como pide la prueba aunque falten
     */
    public record Tomas(List<PuntoDeTomas> puntos, List<Toma> tomas) {

        public Tomas {
            puntos = List.copyOf(puntos);
            tomas = List.copyOf(tomas);
        }

        /**
         * Un punto: su cabecera de dos columnas y sus resultados.
         *
         * @param nominal «Nominal 20,0» en un punto con nominal, que ocupa las dos columnas con una sola lectura por
         *     toma; nulo en un punto libre, que lleva «Patrón» y «Equipo»
         * @param mediaPatron la media del patrón como se imprime, o «—» en un punto con nominal y mientras no se calcule
         * @param media la media del equipo
         */
        public record PuntoDeTomas(
                String etiqueta,
                String nominal,
                String mediaPatron,
                String media,
                String error,
                String desviacion,
                String incertidumbre,
                String emp,
                String conforme,
                boolean marcado,
                boolean fuera) {

            /** Si lleva la columna del patrón: un punto libre. */
            public boolean conPatron() {
                return nominal == null;
            }
        }

        /**
         * Una toma: lo que se leyó en ella en cada punto, en el orden de los puntos.
         *
         * @param lecturas una por punto
         */
        public record Toma(int numero, List<Lectura> lecturas) {

            public Toma {
                lecturas = List.copyOf(lecturas);
            }
        }

        /**
         * Lo leído en una toma de un punto, con «—» donde falta.
         *
         * @param patron nulo en un punto con nominal, que no lleva columna del patrón
         */
        public record Lectura(String patron, String equipo) {
        }
    }

    /**
     * La repetibilidad de una balanza en columnas (lote B, 2026-12-15, maqueta {@code Gen-Balanza-2-Rep-A}): a la
     * izquierda las lecturas, una columna por carga; al centro los resultados de cada carga. Cada texto es el mismo
     * de la fila de esa carga en {@link Prueba#filas()}: no se calcula ni se redondea nada aquí.
     *
     * @param lecturas una fila por lectura, tantas como pide la prueba aunque falten
     * @param referencia «Patrón» bajo «Lectura» y «Resultado» cuando ningún punto tiene nominal: la referencia de cada
     *     carga es entonces la lectura del patrón, como dice la cabecera de la misma prueba en renglones. Nula con
     *     nominales, como en la maqueta, y con los dos mezclados, donde cada carga dice el suyo
     */
    public record Columnas(List<Carga> cargas, List<FilaDeLectura> lecturas, String referencia) {

        public Columnas {
            cargas = List.copyOf(cargas);
            lecturas = List.copyOf(lecturas);
        }

        /**
         * Una carga, en la cabecera de su columna y con sus resultados.
         *
         * @param tipoReferencia «nominal» o «patrón» bajo la referencia cuando la prueba los mezcla; nulo si no
         * @param marcado si es conforme pero |E| + U supera el EMP: va con *
         * @param fuera si no es conforme
         */
        public record Carga(
                String etiqueta,
                String referencia,
                String tipoReferencia,
                String media,
                String error,
                String desviacion,
                String incertidumbre,
                String emp,
                String conforme,
                boolean marcado,
                boolean fuera) {
        }

        /** Una lectura de cada carga, con «—» donde falta. */
        public record FilaDeLectura(int numero, List<String> valores) {

            public FilaDeLectura {
                valores = List.copyOf(valores);
            }
        }
    }

    /**
     * El plato de una balanza visto desde arriba, en un lienzo de 200 × 200 con el frente abajo (lote B, 2026-12-15).
     *
     * @param descripcion lo que dice el dibujo a quien no lo ve: su {@code aria-label}
     */
    public record Plato(List<Marca> marcas, String descripcion) {

        public Plato {
            marcas = List.copyOf(marcas);
        }

        /** Una posición en su sitio, con el número de su fila en la tabla. */
        public record Marca(int numero, String nombre, double x, double y) {
        }
    }

    /**
     * Un punto en su fila. Lo que no tiene resultado —un borrador a medias, un equipo fuera de servicio— lleva la raya.
     *
     * @param tipoReferencia «nominal» o «patrón» bajo la referencia cuando la prueba los mezcla; nulo si no
     * @param lectura la única lectura, fuera de la repetibilidad
     * @param lecturas las lecturas de la repetibilidad en líneas de diez como mucho
     * @param marcado si es conforme pero |E| + U supera el EMP: va con *
     * @param fuera si no es conforme
     * @param lecturasPatron con el patrón leído en cada toma (2026-12-15), lo que marcó en cada una, en líneas como las
     *     del equipo y por número de toma, con «—» donde falta; entonces las del equipo también van por número de toma,
     *     para que cada columna sea una toma. Vacía en todo punto sin patrón por toma, que se imprime como siempre
     */
    public record Fila(
            String punto,
            String referencia,
            String tipoReferencia,
            String lectura,
            List<List<String>> lecturas,
            String media,
            String error,
            String desviacion,
            String incertidumbre,
            String emp,
            String conforme,
            boolean marcado,
            boolean fuera,
            List<List<String>> lecturasPatron) {

        public Fila {
            lecturas = lecturas.stream().map(List::copyOf).toList();
            lecturasPatron = lecturasPatron == null ? List.of() : lecturasPatron.stream().map(List::copyOf).toList();
        }

        /** Sin patrón por toma. */
        public Fila(
                String punto,
                String referencia,
                String tipoReferencia,
                String lectura,
                List<List<String>> lecturas,
                String media,
                String error,
                String desviacion,
                String incertidumbre,
                String emp,
                String conforme,
                boolean marcado,
                boolean fuera) {
            this(punto, referencia, tipoReferencia, lectura, lecturas, media, error, desviacion, incertidumbre, emp,
                    conforme, marcado, fuera, List.of());
        }

        /** Si lleva las tomas del patrón junto a las del equipo. */
        public boolean conPatronPorToma() {
            return !lecturasPatron.isEmpty();
        }
    }

    /**
     * La nota bajo la tabla de una prueba.
     *
     * @param texto «5 de 5 conformes, ninguno con *.»
     * @param asterisco si la prueba tiene algún punto con *: lleva su leyenda
     * @param daga si tiene algún EMP interpolado: lleva su leyenda
     * @param remate la frase que la cierra, tras las leyendas: «El número de cada fila es el del dibujo.» bajo el
     *     plato de una balanza (lote B); nula en el resto
     */
    public record Nota(String texto, boolean asterisco, boolean daga, String remate) {

        public Nota(String texto, boolean asterisco, boolean daga) {
            this(texto, asterisco, daga, null);
        }

        /** La misma nota, cerrada con esa frase. */
        public Nota conRemate(String frase) {
            return new Nota(texto, asterisco, daga, frase);
        }
    }

    /**
     * La gráfica de una prueba, en unidades de un lienzo de {@code ancho} × el alto de su trazado: el error de cada
     * punto con su ±U sobre la banda de su EMP. Ya calculada: la plantilla solo pinta.
     *
     * @param ancho {@link #ANCHO} junto a la tabla de una prueba, {@link #ANCHO_ESTRECHO} a la derecha de la
     *     repetibilidad en columnas de una balanza (lote B), o {@link #ANCHO_LARGOS} junto a una exactitud con números
     *     largos (2026-12-16)
     * @param izquierda dónde está el eje: {@link #IZQUIERDA}, o más a la derecha si la etiqueta más larga del eje no
     *     cabe antes —«+0,001» no cabía y salía sin el signo—
     * @param trazado lo que cambia con el alto: {@link Trazado#BAJO}, el de 150 de siempre, o
     *     {@link Trazado#ALTO_TOMAS}, la de 340 × 200 bajo los resultados del patrón en cada toma (2026-12-15)
     * @param leyenda lo que se lee bajo la gráfica: en la estrecha, sin «del punto», que no cabe
     * @param descripcion lo que la gráfica dice a quien no la ve, su {@code aria-label}: la frase entera a cualquier
     *     ancho, porque no ocupa sitio
     */
    public record Grafica(
            int ancho, Trazado trazado, int izquierda, double ceroY, List<Banda> bandas, List<Marca> marcas,
            List<Punto> puntos, String leyenda, String descripcion) {

        public static final int ANCHO = 300;
        public static final int ANCHO_ESTRECHO = 200;

        /** Junto a una exactitud cuyos números no caben al lado de la de 300 (maqueta Gen-Balanza-2-Largos): 220. */
        public static final int ANCHO_LARGOS = 220;

        /** La de los resultados del patrón en cada toma, bajo su nota (maqueta Gen-TH-2): 340 × 200. */
        public static final int ANCHO_TOMAS = 340;

        public static final int ALTO = 150;
        /** El eje, si las etiquetas caben antes: lo menos, para que ninguna gráfica de antes se mueva. */
        public static final int IZQUIERDA = 34;

        /** Lo que va entre el final de una etiqueta del eje y el eje. */
        public static final int ANTES_DEL_EJE = 5;
        public static final int ARRIBA = 8;
        public static final int ABAJO = 128;

        /** Lo que queda libre a la derecha del eje, a cualquier ancho. */
        static final int MARGEN_DERECHO = 6;

        public Grafica {
            java.util.Objects.requireNonNull(trazado, "Una gráfica dice su alto");
            bandas = List.copyOf(bandas);
            marcas = List.copyOf(marcas);
            puntos = List.copyOf(puntos);
        }

        /** El borde derecho de lo dibujado: 294 en la de 300, 194 en la de 200. */
        public int derecha() {
            return derechaDe(ancho);
        }

        /** El borde derecho de una gráfica de ese ancho. */
        public static int derechaDe(int ancho) {
            return ancho - MARGEN_DERECHO;
        }

        /**
         * Lo que cambia con el alto del lienzo: dónde empieza y acaba el eje, la línea de las etiquetas de los puntos, el
         * radio del punto, el grosor del bigote y el ancho máximo de la banda. {@link #BAJO} es el de siempre y no cambia
         * ni un píxel; {@link #ALTO_TOMAS} es el de la maqueta Gen-TH-2, con todo un poco más grande.
         *
         * @param radioFuera el de un punto no conforme, un poco mayor y con borde
         * @param bigote la mitad del ancho de los topes del bigote
         */
        public record Trazado(
                int alto, int arriba, int abajo, int etiqueta, int radio, int radioFuera, double grosor, int bigote,
                double bandaMaxima) {

            public static final Trazado BAJO = new Trazado(ALTO, ARRIBA, ABAJO, ALTO - 6, 4, 5, 1.5, 5, 40);

            public static final Trazado ALTO_TOMAS = new Trazado(200, 10, 172, 192, 6, 7, 2, 8, 62);
        }
    }

    public record Banda(double x, double y, double ancho, double alto) {
    }

    public record Marca(double y, String texto) {
    }

    /**
     * Un punto de la gráfica.
     *
     * @param y nulo si el punto no tiene resultado: solo lleva su banda y su etiqueta
     * @param arriba el extremo E + U del bigote; nulo como {@code y}
     * @param abajo el extremo E − U; nulo como {@code y}
     */
    public record Punto(double x, Double y, Double arriba, Double abajo, String etiqueta, boolean fuera) {
    }

    /** El resumen de resultados, con la fila del total si hay más de un parámetro. */
    public record Resumen(List<FilaResumen> filas, FilaResumen total) {

        public Resumen {
            filas = List.copyOf(filas);
        }
    }

    public record FilaResumen(
            String parametro, String conformes, String marcados, String errorMayor, String donde, String uMayor) {
    }

    /**
     * La declaración de la incertidumbre: el texto de cómo se calculó, el patrón que la decide en cada parámetro con
     * su U y su k, y la resolución.
     *
     * @param nota «La resolución cuenta dos veces…» cuando algún parámetro la cuenta en cero; nula si no
     */
    public record Incertidumbre(String texto, List<FilaIncertidumbre> filas, String nota) {

        public Incertidumbre {
            filas = List.copyOf(filas);
        }
    }

    public record FilaIncertidumbre(String parametro, String patron, String u, String k, String resolucion) {
    }

    /**
     * La declaración de conformidad.
     *
     * @param leyenda la del * si algún punto lo lleva; nula si no
     */
    public record Conformidad(String texto, String leyenda) {
    }
}

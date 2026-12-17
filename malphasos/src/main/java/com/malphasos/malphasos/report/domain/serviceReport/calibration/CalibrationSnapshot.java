package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * La plantilla de calibración del tipo del equipo <b>tal como estaba un día</b>: el método, y por parámetro sus
 * pruebas y sus puntos con el EMP de cada uno. Es lo que un borrador lee en vivo de la plantilla y lo que
 * el cierre congela en el documento del reporte (versión 3), como se congela la tolerancia de una verificación.
 *
 * <p>No lleva lo que mide el reporte —resolución, lecturas, patrones—, que está en su sección de calibración y
 * es suyo. Lleva sí la regla con la que se decidió y el cálculo, para que un informe sepa con qué regla se
 * leyó: si un día cambian, los cerrados antes siguen diciendo la suya.
 *
 * <p>Desde el lote B (2026-12-15, decidido por el usuario) lleva también la <b>familia</b> de la calibración, que
 * decide el diseño del informe: la de balanzas dibuja el plato y pone la repetibilidad en columnas. Se congela al
 * cerrar como lo demás, de modo que cambiar después la calibración de un tipo no cambia un informe ya firmado.
 *
 * @param reglaDecision cómo se decide la conformidad; hoy {@value #ACEPTACION_SIMPLE}
 * @param calculo la versión de la forma de calcular la incertidumbre; hoy {@value #GUM_1}
 * @param familia el nombre de la familia de la calibración —{@value #BALANZAS} o {@code TERMOMETRIA}—, nulo en un
 *     documento congelado antes del lote B. Es texto y no el enum del catálogo por la misma razón que la forma de una
 *     prueba: un documento congelado se tiene que poder leer aunque el código cambie sus familias. Una que no se
 *     conoce se lee y se imprime con el diseño genérico
 */
public record CalibrationSnapshot(
        String metodo, List<Parameter> parametros, String reglaDecision, String calculo, String familia) {

    /** Conforme si {@code |E| ≤ EMP}; la incertidumbre se imprime al lado y marca con {@code *}. */
    public static final String ACEPTACION_SIMPLE = "ACEPTACION_SIMPLE";

    /** La GUM (JCGM 100:2008): s/√n, U/k del patrón y d/(2√3) en cuadratura, con k = 2. */
    public static final String GUM_1 = "GUM-1";

    /** La familia de las balanzas, básculas y grameras, con diseño propio del informe desde el lote B. */
    public static final String BALANZAS = "BALANZAS";

    /** La de los termohigrómetros y termómetros, con diseño propio de la repetibilidad desde el 2026-12-15. */
    public static final String TERMOMETRIA = "TERMOMETRIA";

    public CalibrationSnapshot {
        parametros = parametros == null ? List.of() : List.copyOf(parametros);
        reglaDecision = reglaDecision == null ? ACEPTACION_SIMPLE : reglaDecision;
        calculo = calculo == null ? GUM_1 : calculo;
    }

    /** Sin familia: la forma de un documento congelado antes del lote B. */
    public CalibrationSnapshot(String metodo, List<Parameter> parametros, String reglaDecision, String calculo) {
        this(metodo, parametros, reglaDecision, calculo, null);
    }

    public CalibrationSnapshot(String metodo, List<Parameter> parametros) {
        this(metodo, parametros, ACEPTACION_SIMPLE, GUM_1);
    }

    /**
     * Si es de la familia de las balanzas, y por eso se imprime con su diseño. Sin el prefijo {@code is} a propósito:
     * Jackson no lo toma por una propiedad y no lo escribe en el documento congelado, que ya lleva la familia.
     */
    public boolean esDeBalanzas() {
        return BALANZAS.equals(familia);
    }

    /** Si es de termometría. Sin el prefijo {@code is}, por lo mismo que {@link #esDeBalanzas}. */
    public boolean esDeTermometria() {
        return TERMOMETRIA.equals(familia);
    }

    public Optional<Parameter> parametro(UUID idParametro) {
        return parametros.stream().filter(p -> p.id().equals(idParametro)).findFirst();
    }

    /**
     * Un parámetro de la plantilla.
     *
     * @param unidad el símbolo de su unidad, para imprimirlo sin consultar nada
     */
    public record Parameter(
            UUID id, String nombre, UUID idUnidad, String unidad, boolean resolucionEnCero, List<Test> pruebas) {

        public Parameter {
            Objects.requireNonNull(id, "Un parámetro de la plantilla tiene su identificador");
            pruebas = pruebas == null ? List.of() : List.copyOf(pruebas);
        }

        /** El punto con ese identificador, de cualquiera de sus pruebas. */
        public Optional<Point> punto(UUID idPunto) {
            return pruebas.stream().flatMap(prueba -> prueba.puntos().stream())
                    .filter(punto -> punto.id().equals(idPunto)).findFirst();
        }

        /** La prueba a la que pertenece ese punto. */
        public Optional<Test> pruebaDe(UUID idPunto) {
            return pruebas.stream()
                    .filter(prueba -> prueba.puntos().stream().anyMatch(punto -> punto.id().equals(idPunto)))
                    .findFirst();
        }
    }

    /**
     * Una prueba: su forma —{@code EXACTITUD}, {@code POSICIONES} o {@code REPETIBILIDAD}—, cuántas lecturas se
     * toman por punto y, en las posiciones, la carga.
     */
    public record Test(UUID id, String forma, int repeticiones, BigDecimal carga, List<Point> puntos) {

        public static final String EXACTITUD = "EXACTITUD";
        public static final String POSICIONES = "POSICIONES";
        public static final String REPETIBILIDAD = "REPETIBILIDAD";

        public Test {
            puntos = puntos == null ? List.of() : List.copyOf(puntos);
        }

        /**
         * Si ese punto de esta prueba es libre (V71): sin nominal y fuera de una prueba de posiciones. Solo un punto
         * libre lleva la lectura del patrón, <b>una por punto</b> también en la repetibilidad —el patrón se lee una vez
         * y el equipo en cada toma, decidido por el usuario el 2026-12-16—, y el error se calcula contra ella; en los
         * demás la referencia es el nominal o la carga. Es la única definición de la regla: la usan la evaluación y el
         * registro de lecturas.
         */
        public boolean admiteLecturaPatron(Point punto) {
            return !POSICIONES.equals(forma) && punto.valor() == null;
        }
    }

    /**
     * Un punto: su valor nominal, el nombre de su posición o ninguno de los dos —un punto libre, que se compara
     * contra la lectura del patrón (V71)—, y su error máximo permitido. En un documento congelado, {@code valor} es
     * nulo en un punto libre.
     */
    public record Point(UUID id, int orden, BigDecimal valor, String posicion, BigDecimal emp, boolean empInterpolado) {
    }
}

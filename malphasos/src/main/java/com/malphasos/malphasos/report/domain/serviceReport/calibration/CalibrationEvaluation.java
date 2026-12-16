package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator.PointResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator.PrintedPoint;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Lo que una calibración dice una vez leída contra su plantilla: cada parámetro con sus pruebas y puntos, lo
 * medido, los resultados que ya se pueden calcular y lo que falta para cerrar. La produce
 * {@link CalibrationEvaluator} mientras el reporte es borrador y al cerrarlo; de uno cerrado en versión 4 sale de lo
 * que el cierre congeló, {@link CalibrationResults}, sin volver a calcular nada (2026-12-11). Uno en versión 3 se
 * recalcula contra su plantilla congelada y el día de su cierre.
 *
 * @param puntosTotales cuántos puntos tiene la plantilla, de todos sus parámetros
 * @param puntosCompletos cuántos de ellos tienen todas sus lecturas y su referencia —en un punto libre, la lectura
 *     del patrón—, en un parámetro al día
 * @param obsoletos cuántos parámetros de la plantilla tienen lecturas hechas contra una versión que ya no existe
 * @param huerfanos cuántos parámetros guarda el reporte que la plantilla ya no tiene; no impiden cerrar
 * @param faltantes lo que falta para poder cerrar, dicho para una persona; vacía si está completo
 * @param hayNoConforme si algún punto calculado no es conforme: con eso el equipo no puede quedar operativo
 */
public record CalibrationEvaluation(
        AmbientConditions condiciones,
        List<ParameterEvaluation> parametros,
        int puntosTotales,
        int puntosCompletos,
        int obsoletos,
        int huerfanos,
        List<String> faltantes,
        boolean hayNoConforme) {

    public CalibrationEvaluation {
        parametros = List.copyOf(parametros);
        faltantes = List.copyOf(faltantes);
    }

    /** Si no falta nada para cerrar. */
    public boolean completo() {
        return faltantes.isEmpty();
    }

    /**
     * Un parámetro leído.
     *
     * @param resolucion la que se registró en este reporte; nula si no se ha dicho
     * @param resolucionAnterior la del último reporte cerrado de este equipo, solo una sugerencia: no se guarda
     *     hasta que el ingeniero la registre; nula si no hay
     * @param obsoleto si lo registrado en el reporte es de una versión de la plantilla que ya no existe: su unidad
     *     cambió, o cita un punto que ya no está, una lectura que la prueba ya no declara o una lectura del patrón en
     *     un punto que no la admite
     * @param idPatron el patrón que decide la incertidumbre de todos sus puntos, el de mayor {@code U/k} (D3); nulo si
     *     el parámetro no tiene ninguno copiado en su unidad. Es el que el informe imprime como patrón del cálculo
     */
    public record ParameterEvaluation(
            UUID id,
            String nombre,
            UUID idUnidad,
            String unidad,
            boolean resolucionEnCero,
            BigDecimal resolucion,
            BigDecimal resolucionAnterior,
            boolean obsoleto,
            List<StandardEvaluation> patrones,
            List<TestEvaluation> pruebas,
            UUID idPatron) {

        public ParameterEvaluation {
            patrones = List.copyOf(patrones);
            pruebas = List.copyOf(pruebas);
        }
    }

    /**
     * Un patrón de un parámetro, con su incertidumbre típica y si su certificado vale el día de la lectura.
     *
     * @param otraUnidad si se copió en otra unidad que la del parámetro de hoy: no entra al presupuesto y hay que
     *     elegir el patrón otra vez. No se llama {@code obsoleto} para no confundirse con el del parámetro, que habla de
     *     las lecturas
     */
    public record StandardEvaluation(
            CalibrationStandardCopy copia, BigDecimal uTipica, boolean vigente, boolean otraUnidad) {
    }

    public record TestEvaluation(
            UUID id, String forma, int repeticiones, BigDecimal carga, List<PointEvaluation> puntos) {

        public TestEvaluation {
            puntos = List.copyOf(puntos);
        }
    }

    /**
     * Un punto con lo que se leyó en él.
     *
     * @param valor el nominal; nulo en una posición y en un punto libre (V71)
     * @param lecturaPatron lo que marcó el patrón, solo en un punto libre de exactitud; nula mientras no se anote
     * @param referencia {@code p}, contra lo que se calcula el error: el nominal, la carga en una posición o la lectura
     *     del patrón en un punto libre de exactitud; nula en un punto libre sin esa lectura. Con el patrón en cada
     *     toma, la media de lo que marcó, sin redondear, y nula mientras le falte alguna
     * @param lecturas las del equipo
     * @param lecturasPatron las del patrón en cada toma, solo en un punto libre de repetibilidad (2026-12-15); vacía en
     *     los demás
     * @param completo con todas sus lecturas y con referencia; con el patrón en cada toma, las tomas 1..n en las dos
     *     listas
     * @param resultado nulo mientras el punto no esté completo o falte la resolución o un patrón
     * @param impreso lo mismo, redondeado como se imprime
     */
    public record PointEvaluation(
            UUID id,
            int orden,
            BigDecimal valor,
            String posicion,
            BigDecimal emp,
            boolean empInterpolado,
            BigDecimal lecturaPatron,
            BigDecimal referencia,
            List<PointReading> lecturas,
            List<PointReading> lecturasPatron,
            boolean completo,
            PointResult resultado,
            PrintedPoint impreso) {

        public PointEvaluation {
            lecturas = List.copyOf(lecturas);
            lecturasPatron = lecturasPatron == null ? List.of() : List.copyOf(lecturasPatron);
        }
    }
}

package com.malphasos.malphasos.report.infrastructure.input.model.response;

import com.malphasos.malphasos.report.application.model.CalibrationView;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator.PointResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator.PrintedPoint;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * La calibración de un reporte (lote 2, 2026-12-10): la plantilla del tipo, lo que el reporte registró contra ella
 * y lo que de eso se calcula. De un borrador sale en vivo de la plantilla de hoy; de uno cerrado, de la que se
 * congeló al cerrar.
 *
 * <p>De un borrador, lo calculado se recalcula con cada lectura, con las mismas lecturas y las mismas copias de los
 * patrones, y da lo mismo. De uno cerrado en versión 4 sale de lo que su cierre congeló (2026-12-11), sin volver a
 * calcular: un cambio del cálculo no cambia lo que responde. Uno en versión 3 se recalcula contra su plantilla
 * congelada y el día de su cierre.
 */
@Schema(name = "CalibrationResponse")
public record CalibrationResponse(
        UUID idReporte,
        ReportState estado,
        @Schema(description = "Si sale de lo que el cierre congelo y no de la plantilla de hoy") boolean congelado,
        @Schema(description = "El metodo de calibracion que imprime la portada") String metodo,
        @Schema(description = "Con que regla se decide la conformidad", example = "ACEPTACION_SIMPLE")
        String reglaDecision,
        @Schema(description = "Con que version del calculo de la incertidumbre", example = "GUM-1") String calculo,
        Conditions condiciones,
        @Schema(description = "Si no falta nada para cerrar") boolean completo,
        @Schema(description = "Lo que falta para cerrar, dicho para una persona; vacia si esta completo")
        List<String> faltantes,
        @Schema(description = "Cuantos puntos de la plantilla estan completos —todas sus lecturas y, en un punto libre,"
                + " la lectura del patron—, de cuantos")
        Progress avance,
        @Schema(description = "Cuantos parametros tienen lecturas hechas contra una version de la plantilla que"
                + " ya no existe: hay que volver a enviarlos para poder cerrar")
        int obsoletos,
        @Schema(description = "Cuantos parametros guarda el reporte que la plantilla ya no tiene; no impiden cerrar")
        int huerfanos,
        @Schema(description = "Si algun punto calculado esta fuera del error maximo permitido: con eso el equipo no"
                + " puede quedar operativo")
        boolean hayNoConforme,
        List<Parameter> parametros) {

    @Schema(name = "CalibrationConditions")
    public record Conditions(
            @Schema(description = "°C") BigDecimal temperaturaInicial,
            @Schema(description = "°C") BigDecimal temperaturaFinal,
            @Schema(description = "%HR") BigDecimal humedadInicial,
            @Schema(description = "%HR") BigDecimal humedadFinal,
            @Schema(description = "hPa; opcional") BigDecimal presion) {
    }

    @Schema(name = "CalibrationProgress")
    public record Progress(int puntosCompletos, int puntosTotales) {
    }

    @Schema(name = "CalibrationParameter")
    public record Parameter(
            UUID id,
            String nombre,
            UUID idUnidad,
            @Schema(description = "El simbolo de la unidad", example = "°C") String unidad,
            @Schema(description = "Si la resolucion entra dos veces en el presupuesto, como en una bascula")
            boolean resolucionEnCero,
            @Schema(description = "La que se registro en este reporte; nula mientras no se diga") BigDecimal resolucion,
            @Schema(description = "La del ultimo reporte cerrado de este equipo: solo una sugerencia, no se guarda"
                    + " hasta que se registre. Nula si no hay, y siempre nula en un reporte cerrado")
            BigDecimal resolucionAnterior,
            @Schema(description = "Si lo registrado es de una version de la plantilla que ya no existe: no se calcula"
                    + " nada hasta volver a enviarlo")
            boolean obsoleto,
            List<Standard> patrones,
            List<Test> pruebas) {
    }

    @Schema(name = "CalibrationStandard")
    public record Standard(
            UUID id,
            boolean desdeOrden,
            @Schema(description = "El dia en que se tomo la copia") LocalDate copiado,
            String nombre,
            String marca,
            String serie,
            String certificado,
            LocalDate vencimiento,
            String modelo,
            String codigoInterno,
            String rango,
            String resolucion,
            LocalDate fechaCalibracion,
            String empresaCalibradora,
            @Schema(description = "La U expandida de su certificado, en la unidad del parametro")
            BigDecimal incertidumbre,
            @Schema(description = "Su factor de cobertura k") BigDecimal factorCobertura,
            @Schema(description = "U/k: lo que entra al presupuesto") BigDecimal uTipica,
            @Schema(description = "Si su certificado vale el dia de la lectura: hoy, o el del cierre en un reporte cerrado")
            boolean vigente,
            @Schema(description = "Si se copio en otra unidad que la del parametro de hoy: no entra al presupuesto y"
                    + " hay que elegirlo otra vez")
            boolean otraUnidad) {
    }

    @Schema(name = "CalibrationTest")
    public record Test(
            UUID id,
            @Schema(description = "EXACTITUD, POSICIONES o REPETIBILIDAD") String forma,
            int repeticiones,
            @Schema(description = "La carga de la prueba de posiciones; nula en las demas") BigDecimal carga,
            List<Point> puntos) {
    }

    @Schema(name = "CalibrationPoint")
    public record Point(
            UUID id,
            int orden,
            @Schema(description = "El valor nominal; nulo en una posicion y en un punto libre (V71)") BigDecimal valor,
            @Schema(description = "El nombre de la posicion; nulo fuera de la prueba de posiciones") String posicion,
            @Schema(description = "El error maximo permitido, absoluto y en la unidad del parametro") BigDecimal emp,
            @Schema(description = "Si el EMP se calculo por interpolacion: se imprime con †") boolean empInterpolado,
            @Schema(description = "Lo que marco el patron, una vez por punto, en un punto libre de exactitud (V71); nula"
                    + " mientras no se anote y en los demas puntos. Un reporte de antes del 2026-12-15 la puede traer"
                    + " tambien en un punto libre de repetibilidad: en un borrador su parametro es obsoleto y se vuelve"
                    + " a enviar con lecturasPatron; en uno cerrado, es la referencia contra la que se firmo")
            BigDecimal lecturaPatron,
            @Schema(description = "p, contra lo que se calcula el error: el valor nominal, la carga en una posicion, la"
                    + " lectura del patron en un punto libre de exactitud o, en un punto libre de repetibilidad, la media"
                    + " de lo que marco el patron en cada toma, sin redondear. Nula en un punto libre al que le falta"
                    + " alguna lectura del patron")
            BigDecimal referencia,
            @Schema(description = "Las lecturas del equipo, por su numero de toma") List<Reading> lecturas,
            @Schema(description = "Lo que marco el patron en cada toma, solo en un punto libre de repetibilidad: la"
                    + " pareja de una lectura del equipo es la de la misma secuencia. Siempre presente; vacia en los"
                    + " demas puntos y mientras no se anote ninguna")
            List<Reading> lecturasPatron,
            @Schema(description = "Si tiene todas las lecturas que su prueba declara y su referencia: en un punto"
                    + " libre de exactitud, la lectura del patron; en uno de repetibilidad, las del patron de todas las"
                    + " tomas")
            boolean completo,
            @Schema(description = "Nulo mientras el punto no este completo o falte la resolucion o un patron")
            Result resultado) {
    }

    @Schema(name = "CalibrationReading")
    public record Reading(int secuencia, BigDecimal valor) {
    }

    @Schema(name = "CalibrationResult")
    public record Result(
            @Schema(description = "x̄, sin redondear") BigDecimal media,
            @Schema(description = "E = x̄ − p, sin redondear") BigDecimal error,
            @Schema(description = "s de la muestra; nula con una sola lectura") BigDecimal desviacion,
            int lecturas,
            @Schema(description = "s/√n; cero con una sola lectura") BigDecimal uRepetibilidad,
            @Schema(description = "U/k del patron") BigDecimal uPatron,
            @Schema(description = "d/(2√3)") BigDecimal uResolucion,
            @Schema(description = "Lo mismo otra vez si el parametro cuenta la resolucion del cero; si no, cero")
            BigDecimal uResolucionEnCero,
            @Schema(description = "u_c") BigDecimal uCombinada,
            @Schema(description = "U = 2·u_c, sin redondear") BigDecimal uExpandida,
            @Schema(description = "|E| ≤ EMP, decidido con lo sin redondear") boolean conforme,
            @Schema(description = "|E| + U > EMP: el punto que se imprime con *") boolean marcado,
            @Schema(description = "Lo que se imprime: U a dos cifras significativas hacia arriba, x̄ y E a la posicion"
                    + " de la ultima cifra de U, y s a dos cifras; cada uno como el texto exacto del informe")
            Printed impreso) {
    }

    /**
     * Lo que el informe imprime de un punto, <b>como texto</b> (decidido por el usuario el 2026-12-11): un número JSON
     * pierde los ceros de la derecha —0,10 llega como 0.1—, y la pantalla enseñaría otra cifra que la que se firma.
     * Cada campo es el {@code toPlainString()} del valor impreso: con punto decimal, sin exponente y con sus ceros.
     *
     * <p><b>El signo</b> (2026-12-11): el texto lleva un «-» ASCII en los negativos y nada en los positivos, y es
     * quien lo pinta —la pantalla y el informe en PDF, los dos igual— el que compone «+», «−» (U+2212) y «±». El
     * contrato lo dice en cada campo para que el informe siga la misma convención que la pantalla.
     */
    @Schema(name = "CalibrationPrinted")
    public record Printed(
            @Schema(description = "x̄ como la imprime el informe: a la posicion de la ultima cifra de U, tambien decenas"
                    + " o centenas si U no tiene decimales (GUM 7.2.6), con la mitad alejandose del cero." + FORMA,
                    example = "20.48")
            String media,
            @Schema(description = "La media de lo que marco el patron en cada toma, como la imprime el informe: igual"
                    + " que la del equipo. Nula donde el patron no se lee en cada toma." + FORMA, example = "20.45")
            String mediaPatron,
            @Schema(description = "E como lo imprime el informe: a la posicion de la ultima cifra de U, tambien"
                    + " decenas o centenas si U no tiene decimales (GUM 7.2.6), con la mitad alejandose del cero; si"
                    + " redondea a cero, sin signo." + FORMA, example = "-0.02")
            String error,
            @Schema(description = "s como la imprime el informe: dos cifras significativas con sus ceros (0.10,"
                    + " 0.020), y si es cero, con los decimales de U (0.00; 0 si U no tiene decimales). Nula con una"
                    + " sola lectura." + FORMA, example = "0.042")
            String desviacion,
            @Schema(description = "U como la imprime el informe: dos cifras significativas hacia arriba, con sus"
                    + " ceros." + FORMA, example = "0.31")
            String uExpandida) {

        /** Cómo se escribe cada campo y qué hace con él quien lo pinta: lo mismo en los cinco. */
        private static final String FORMA = " Texto exacto con punto decimal y sin exponente, con un - ASCII si es"
                + " negativo y nada si es positivo; la pantalla y el informe cambian el punto por coma y componen el"
                + " signo: + en positivos, − tipográfico en negativos, ± antes de U";
    }

    public static CalibrationResponse from(CalibrationView vista) {
        CalibrationEvaluation e = vista.evaluacion();

        return new CalibrationResponse(
                vista.idReporte(), vista.estado(), vista.congelado(), vista.metodo(), vista.reglaDecision(),
                vista.calculo(),
                new Conditions(e.condiciones().temperaturaInicial(), e.condiciones().temperaturaFinal(),
                        e.condiciones().humedadInicial(), e.condiciones().humedadFinal(), e.condiciones().presion()),
                e.completo(), e.faltantes(), new Progress(e.puntosCompletos(), e.puntosTotales()), e.obsoletos(),
                e.huerfanos(), e.hayNoConforme(),
                e.parametros().stream().map(CalibrationResponse::parametro).toList());
    }

    private static Parameter parametro(CalibrationEvaluation.ParameterEvaluation p) {
        return new Parameter(p.id(), p.nombre(), p.idUnidad(), p.unidad(), p.resolucionEnCero(), p.resolucion(),
                p.resolucionAnterior(), p.obsoleto(),
                p.patrones().stream().map(CalibrationResponse::patron).toList(),
                p.pruebas().stream().map(CalibrationResponse::prueba).toList());
    }

    private static Standard patron(CalibrationEvaluation.StandardEvaluation s) {
        var c = s.copia();

        return new Standard(c.id(), c.desdeOrden(), c.copiado(), c.nombre(), c.marca(), c.serie(), c.certificado(),
                c.vencimiento(), c.modelo(), c.codigoInterno(), c.rango(), c.resolucion(), c.fechaCalibracion(),
                c.empresaCalibradora(), c.incertidumbre(), c.factorCobertura(), s.uTipica(), s.vigente(), s.otraUnidad());
    }

    private static Test prueba(CalibrationEvaluation.TestEvaluation t) {
        return new Test(t.id(), t.forma(), t.repeticiones(), t.carga(),
                t.puntos().stream().map(CalibrationResponse::punto).toList());
    }

    private static Point punto(CalibrationEvaluation.PointEvaluation p) {
        return new Point(p.id(), p.orden(), p.valor(), p.posicion(), p.emp(), p.empInterpolado(), p.lecturaPatron(),
                p.referencia(), p.lecturas().stream().map(l -> new Reading(l.secuencia(), l.valor())).toList(),
                p.lecturasPatron().stream().map(l -> new Reading(l.secuencia(), l.valor())).toList(),
                p.completo(), p.resultado() == null ? null : resultado(p.resultado(), p.impreso()));
    }

    private static Result resultado(PointResult r, PrintedPoint impreso) {
        return new Result(r.media(), r.error(), r.desviacion(), r.lecturas(), r.uRepetibilidad(), r.uPatron(),
                r.uResolucion(), r.uResolucionEnCero(), r.uCombinada(), r.uExpandida(), r.conforme(), r.marcado(),
                new Printed(texto(impreso.media()), texto(impreso.mediaPatron()), texto(impreso.error()),
                        texto(impreso.desviacion()), texto(impreso.uExpandida())));
    }

    /** El texto que imprime el informe: sin exponente y con la escala del valor, que es la impresa. */
    private static String texto(BigDecimal impreso) {
        return impreso == null ? null : impreso.toPlainString();
    }
}

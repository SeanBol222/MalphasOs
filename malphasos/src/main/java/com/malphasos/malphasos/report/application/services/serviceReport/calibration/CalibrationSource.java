package com.malphasos.malphasos.report.application.services.serviceReport.calibration;

import com.malphasos.malphasos.report.domain.exception.CalibrationNotApplicableException;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluator;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationResults;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * La regla única de <b>de dónde sale lo que una calibración dice</b> (2026-12-11, decidido por el usuario: «congelar
 * al cerrar»): un reporte cerrado lee los resultados que congeló su cierre, y un borrador se calcula con la plantilla
 * de hoy y contra el día de hoy. Hoy la usa la vista de la calibración, y la usará el PDF del informe de calibración
 * cuando exista, de modo que ninguno la decide por su cuenta; y el cierre calcula con {@link #atClose} la lectura que
 * comprueba completa y congela.
 *
 * <p><b>Un cerrado en versión 4 no vuelve a llamar a {@link CalibrationEvaluator} ni al cálculo</b>: el cálculo va a
 * cambiar, y un informe firmado no. <b>Uno en versión 3</b>, cerrado antes de que hubiera resultados que congelar, se
 * recalcula contra su plantilla congelada y el día de su cierre, como hasta entonces. Se conserva a sabiendas aunque
 * hoy no haya ninguno —en desarrollo no hay ninguno, y producción no recibió el lote 2—: es lo que leería uno si
 * apareciera, y no cuesta más que estas líneas.
 */
public final class CalibrationSource {

    private CalibrationSource() {
    }

    /**
     * Lo que una calibración dice, con la plantilla de la que salió.
     *
     * @param congelado si sale de lo que congeló el cierre y no de la plantilla de hoy
     */
    public record Outcome(boolean congelado, CalibrationSnapshot plantilla, CalibrationEvaluation evaluacion) {
    }

    /**
     * La calibración de un reporte.
     *
     * @param plantillaDeHoy la plantilla viva, fotografiada; solo se pide de un borrador
     * @param anteriores la resolución que se sugiere por parámetro de esa plantilla; solo se pide de un borrador
     * @param hoy el día del reloj de la aplicación, contra el que se juzga un borrador
     * @throws CalibrationNotApplicableException si el reporte está cerrado y su informe no congeló una plantilla de
     *     calibración: se cerró sin serlo
     */
    public static Outcome of(
            ServiceReport reporte,
            Supplier<CalibrationSnapshot> plantillaDeHoy,
            Function<CalibrationSnapshot, Map<UUID, BigDecimal>> anteriores,
            LocalDate hoy) {

        if (reporte.getEstado() == ReportState.FINALIZADO) {
            return closed(reporte, hoy);
        }

        CalibrationSnapshot plantilla = plantillaDeHoy.get();

        return new Outcome(false, plantilla, CalibrationEvaluator.evaluate(plantilla, registro(reporte),
                anteriores.apply(plantilla), hoy, reporte.getResultado()));
    }

    /**
     * Lo que la calibración calcula al cerrar: contra la plantilla que el propio documento congela —la de hoy—, con lo
     * medido y el resultado del reporte, y sin sugerencias. Es lo que el cierre comprueba completo y lo que congela,
     * la misma lectura y no dos: {@link #freeze(ReportDocument, CalibrationEvaluation)} la guarda tal cual.
     *
     * @param diaDelCierre el día contra el que se juzgan los certificados de los patrones
     * @return vacío si el documento no lleva plantilla de calibración: no es una calibración
     */
    public static Optional<CalibrationEvaluation> atClose(
            ReportDocument documento, ServiceReport reporte, LocalDate diaDelCierre) {
        if (documento.calibracion() == null) {
            return Optional.empty();
        }

        return Optional.of(CalibrationEvaluator.evaluate(documento.calibracion(), registro(reporte), Map.of(),
                diaDelCierre, reporte.getResultado()));
    }

    /**
     * El documento que congela el cierre, con lo que la calibración calculó ese día: la lectura que dio
     * {@link #atClose} para ese mismo documento.
     */
    public static ReportDocument freeze(ReportDocument documento, CalibrationEvaluation calculada) {
        return documento.conResultadosCalibracion(CalibrationResults.of(calculada));
    }

    /**
     * {@link #atClose} y {@link #freeze(ReportDocument, CalibrationEvaluation)} de una vez, para quien congela sin
     * comprobar nada —un reporte que ya se cerró—. Un documento sin plantilla de calibración se devuelve como está.
     *
     * @param diaDelCierre el día contra el que se juzgan los certificados de los patrones
     */
    public static ReportDocument freeze(ReportDocument documento, ServiceReport reporte, LocalDate diaDelCierre) {
        return atClose(documento, reporte, diaDelCierre)
                .map(calculada -> freeze(documento, calculada))
                .orElse(documento);
    }

    private static Outcome closed(ServiceReport reporte, LocalDate hoy) {
        ReportDocument documento = reporte.getDocumento();
        CalibrationSnapshot congelada = documento == null ? null : documento.calibracion();
        if (congelada == null) {
            throw new CalibrationNotApplicableException("Este reporte se cerró sin calibración: su informe no"
                    + " lleva plantilla de calibración");
        }

        if (documento.resultadosCalibracion() != null) {
            return new Outcome(true, congelada, documento.resultadosCalibracion().evaluation(congelada, registro(reporte)));
        }

        // Versión 3: se cerró antes de que se congelaran los resultados. Los certificados se juzgan contra el día en
        // que se cerró: un certificado que venció después no estaba vencido el día del servicio.
        return new Outcome(true, congelada, CalibrationEvaluator.evaluate(congelada, registro(reporte), Map.of(),
                reporte.diaDelCierre(hoy), reporte.getResultado()));
    }

    private static CalibrationRecord registro(ServiceReport reporte) {
        return reporte.getCalibracion() == null ? CalibrationRecord.empty() : reporte.getCalibracion();
    }
}

package com.malphasos.malphasos.report.application.model;

import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation;
import java.util.UUID;

/**
 * La calibración de un reporte, compuesta para quien la lee (lote 2, 2026-12-10): la plantilla, lo que el
 * reporte registró contra ella y lo que de eso se calcula.
 *
 * <p>De un borrador sale en vivo de la plantilla de hoy; de uno cerrado, de la que se congeló en su documento.
 * Quien lo lee no tiene que saber de cuál salió: {@code congelado} solo lo dice.
 *
 * @param metodo el método de calibración que imprime la portada
 * @param reglaDecision con qué regla se decidió la conformidad
 * @param calculo con qué versión del cálculo de la incertidumbre
 * @param congelado si sale del documento del cierre y no de la plantilla de hoy
 */
public record CalibrationView(
        UUID idReporte,
        ReportState estado,
        boolean congelado,
        String metodo,
        String reglaDecision,
        String calculo,
        CalibrationEvaluation evaluacion) {
}

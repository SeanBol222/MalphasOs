package com.malphasos.malphasos.report.application.services.serviceReport.commands;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Registrar las condiciones ambientales de una calibración. Llegan todas juntas y sustituyen a las anteriores:
 * un valor nulo es un valor que no se ha tomado todavía, no «déjalo como estaba».
 */
public record RecordCalibrationConditionsCommand(
        UUID id,
        BigDecimal temperaturaInicial,
        BigDecimal temperaturaFinal,
        BigDecimal humedadInicial,
        BigDecimal humedadFinal,
        BigDecimal presion) {
}

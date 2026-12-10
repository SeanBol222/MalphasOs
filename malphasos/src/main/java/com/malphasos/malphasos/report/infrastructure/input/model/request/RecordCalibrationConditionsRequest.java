package com.malphasos.malphasos.report.infrastructure.input.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/**
 * Las condiciones ambientales de una calibración, todas juntas: lo que no llega es lo que no se ha tomado.
 * Temperatura en °C, humedad relativa en %HR y presión en hPa.
 */
@Schema(name = "RecordCalibrationConditionsRequest")
public record RecordCalibrationConditionsRequest(
        @Schema(description = "En grados Celsius, al comenzar. Se exige para cerrar") BigDecimal temperaturaInicial,
        @Schema(description = "En grados Celsius, al terminar. Se exige para cerrar") BigDecimal temperaturaFinal,
        @Schema(description = "En %HR, entre 0 y 100, al comenzar. Se exige para cerrar") BigDecimal humedadInicial,
        @Schema(description = "En %HR, entre 0 y 100, al terminar. Se exige para cerrar") BigDecimal humedadFinal,
        @Schema(description = "En hPa. Opcional, tambien para cerrar") BigDecimal presion) {
}

package com.malphasos.malphasos.report.infrastructure.input.model.request;

import com.malphasos.malphasos.shared.infrastructure.input.validation.SaneScale;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/**
 * Las condiciones ambientales de una calibración, todas juntas: lo que no llega es lo que no se ha tomado.
 * Temperatura en °C, humedad relativa en %HR y presión en hPa.
 */
@Schema(name = "RecordCalibrationConditionsRequest")
public record RecordCalibrationConditionsRequest(
        @Schema(description = "En grados Celsius, al comenzar. Se exige para cerrar") @SaneScale BigDecimal temperaturaInicial,
        @Schema(description = "En grados Celsius, al terminar. Se exige para cerrar") @SaneScale BigDecimal temperaturaFinal,
        @Schema(description = "En %HR, entre 0 y 100, al comenzar. Se exige para cerrar") @SaneScale BigDecimal humedadInicial,
        @Schema(description = "En %HR, entre 0 y 100, al terminar. Se exige para cerrar") @SaneScale BigDecimal humedadFinal,
        @Schema(description = "En hPa. Opcional, tambien para cerrar") @SaneScale BigDecimal presion) {
}

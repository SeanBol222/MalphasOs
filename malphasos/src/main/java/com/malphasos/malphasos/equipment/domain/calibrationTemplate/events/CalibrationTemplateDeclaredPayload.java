package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.shared.domain.events.Payload;
import java.util.UUID;

/** De qué tipo es la plantilla y cuántos parámetros quedó con: cero es que se retiró. */
public record CalibrationTemplateDeclaredPayload(UUID idTipoEquipo, int parametros) implements Payload {
}

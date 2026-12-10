package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.shared.domain.events.Payload;
import java.util.List;
import java.util.UUID;

/**
 * De qué tipo es la plantilla y cuántos parámetros quedó con: cero es que se retiró.
 *
 * @param parametrosConUnidadCambiada los parámetros que conservaron su identificador con otra unidad y que, por
 *                                    eso, perdieron los patrones que tenían admitidos
 */
public record CalibrationTemplateDeclaredPayload(
        UUID idTipoEquipo, int parametros, List<UUID> parametrosConUnidadCambiada) implements Payload {

    public CalibrationTemplateDeclaredPayload {
        parametrosConUnidadCambiada = List.copyOf(parametrosConUnidadCambiada);
    }
}

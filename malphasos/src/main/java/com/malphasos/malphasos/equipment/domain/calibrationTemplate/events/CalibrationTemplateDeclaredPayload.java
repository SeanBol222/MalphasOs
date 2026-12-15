package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.shared.domain.events.Payload;
import java.util.List;
import java.util.UUID;

/**
 * De qué calibración es y con cuántos parámetros quedó (V75: ya no es de un tipo, y nunca queda sin parámetros).
 *
 * @param parametrosConUnidadCambiada los parámetros que conservaron su identificador con otra unidad y que, por
 *                                    eso, perdieron los patrones que tenían admitidos
 */
public record CalibrationTemplateDeclaredPayload(
        UUID idPlantilla, int parametros, List<UUID> parametrosConUnidadCambiada) implements Payload {

    public CalibrationTemplateDeclaredPayload {
        parametrosConUnidadCambiada = List.copyOf(parametrosConUnidadCambiada);
    }
}

package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.shared.domain.events.Payload;
import java.util.UUID;

/**
 * La calibración que nació, su nombre, su familia y con cuántos parámetros.
 *
 * @param idOriginal la calibración de la que es copia; nulo si se creó desde cero
 */
public record CalibrationTemplateCreatedPayload(
        UUID idPlantilla, String nombre, CalibrationFamily familia, int parametros, UUID idOriginal)
        implements Payload {
}

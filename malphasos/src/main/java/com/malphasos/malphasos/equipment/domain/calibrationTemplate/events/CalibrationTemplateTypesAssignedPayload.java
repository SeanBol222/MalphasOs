package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.shared.domain.events.Payload;
import java.util.List;
import java.util.UUID;

/** Qué tipos entraron en la calibración y cuáles salieron. Un tipo que entra puede venir de otra. */
public record CalibrationTemplateTypesAssignedPayload(UUID idPlantilla, List<UUID> anadidos, List<UUID> quitados)
        implements Payload {

    public CalibrationTemplateTypesAssignedPayload {
        anadidos = List.copyOf(anadidos);
        quitados = List.copyOf(quitados);
    }
}

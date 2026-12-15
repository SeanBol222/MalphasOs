package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.shared.domain.events.Payload;
import java.util.List;
import java.util.UUID;

/** La calibración retirada y los tipos que se calibraban con ella, que dejan de calibrarse. */
public record CalibrationTemplateDeactivatedPayload(UUID idPlantilla, List<UUID> tiposQuitados) implements Payload {

    public CalibrationTemplateDeactivatedPayload {
        tiposQuitados = List.copyOf(tiposQuitados);
    }
}

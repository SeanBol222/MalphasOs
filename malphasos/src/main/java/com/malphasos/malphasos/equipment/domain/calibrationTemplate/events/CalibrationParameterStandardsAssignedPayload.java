package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.shared.domain.events.Payload;
import java.util.List;
import java.util.UUID;

/** Los patrones de un parámetro, en el orden en que llegaron. */
public record CalibrationParameterStandardsAssignedPayload(UUID idParametro, List<UUID> patrones) implements Payload {

    public CalibrationParameterStandardsAssignedPayload {
        patrones = List.copyOf(patrones);
    }
}

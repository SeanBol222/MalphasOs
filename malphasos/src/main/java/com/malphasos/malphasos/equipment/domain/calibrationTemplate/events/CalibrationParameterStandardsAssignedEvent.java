package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.EventMetadata;

/** Cambiaron los patrones con que se calibra un parámetro de la plantilla. */
public record CalibrationParameterStandardsAssignedEvent(
        EventMetadata metadata, CalibrationParameterStandardsAssignedPayload payload)
        implements DomainEvent<CalibrationParameterStandardsAssignedPayload> {

    public static final String TYPE = "equipment-type.calibration-standards-assigned";
}

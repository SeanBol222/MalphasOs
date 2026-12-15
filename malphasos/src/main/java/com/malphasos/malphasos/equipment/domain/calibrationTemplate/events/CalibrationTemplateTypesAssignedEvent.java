package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.EventMetadata;

/** Cambiaron los tipos de equipo que se calibran con una calibración (V75). */
public record CalibrationTemplateTypesAssignedEvent(EventMetadata metadata, CalibrationTemplateTypesAssignedPayload payload)
        implements DomainEvent<CalibrationTemplateTypesAssignedPayload> {

    public static final String TYPE = "calibration-template.types-assigned";
}

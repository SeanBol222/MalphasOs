package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.EventMetadata;

/** Cambió la plantilla de calibración de un tipo de equipo, o se retiró. */
public record CalibrationTemplateDeclaredEvent(EventMetadata metadata, CalibrationTemplateDeclaredPayload payload)
        implements DomainEvent<CalibrationTemplateDeclaredPayload> {

    public static final String TYPE = "equipment-type.calibration-template-declared";
}

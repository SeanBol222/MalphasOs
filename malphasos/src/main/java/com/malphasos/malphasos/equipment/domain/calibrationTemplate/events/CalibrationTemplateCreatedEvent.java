package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.EventMetadata;

/** Nació una calibración en el catálogo (V75): creada desde cero o duplicada de otra. */
public record CalibrationTemplateCreatedEvent(EventMetadata metadata, CalibrationTemplateCreatedPayload payload)
        implements DomainEvent<CalibrationTemplateCreatedPayload> {

    public static final String TYPE = "calibration-template.created";
}

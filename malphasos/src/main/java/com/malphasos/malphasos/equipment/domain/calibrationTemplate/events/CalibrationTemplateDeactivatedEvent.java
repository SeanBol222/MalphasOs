package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.EventMetadata;

/** Se retiró una calibración (V75): sus tipos dejan de calibrarse en el sistema. */
public record CalibrationTemplateDeactivatedEvent(EventMetadata metadata, CalibrationTemplateDeactivatedPayload payload)
        implements DomainEvent<CalibrationTemplateDeactivatedPayload> {

    public static final String TYPE = "calibration-template.deactivated";
}

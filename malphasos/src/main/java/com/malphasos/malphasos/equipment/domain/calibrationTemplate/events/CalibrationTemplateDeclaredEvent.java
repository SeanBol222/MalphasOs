package com.malphasos.malphasos.equipment.domain.calibrationTemplate.events;

import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.EventMetadata;

/** Cambió una calibración del catálogo: su nombre, su método o sus parámetros (V75). */
public record CalibrationTemplateDeclaredEvent(EventMetadata metadata, CalibrationTemplateDeclaredPayload payload)
        implements DomainEvent<CalibrationTemplateDeclaredPayload> {

    public static final String TYPE = "calibration-template.declared";
}

package com.malphasos.malphasos.equipment.domain.referenceStandard.events;

import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.EventMetadata;

/** Se declararon, cambiaron o se quitaron las incertidumbres del certificado de un equipo patrón. */
public record ReferenceStandardUncertaintiesDeclaredEvent(
        EventMetadata metadata, ReferenceStandardUncertaintiesDeclaredPayload payload)
        implements DomainEvent<ReferenceStandardUncertaintiesDeclaredPayload> {

    public static final String TYPE = "reference-standard.uncertainties-declared";
}

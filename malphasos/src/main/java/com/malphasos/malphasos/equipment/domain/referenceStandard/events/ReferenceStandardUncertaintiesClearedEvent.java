package com.malphasos.malphasos.equipment.domain.referenceStandard.events;

import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.EventMetadata;

/**
 * Cambió el número de certificado de un equipo patrón y, con él, se borraron las incertidumbres que
 * declaraba: eran las del certificado anterior.
 */
public record ReferenceStandardUncertaintiesClearedEvent(
        EventMetadata metadata, ReferenceStandardUncertaintiesClearedPayload payload)
        implements DomainEvent<ReferenceStandardUncertaintiesClearedPayload> {

    public static final String TYPE = "reference-standard.uncertainties-cleared";
}

package com.malphasos.malphasos.equipment.domain.referenceStandard.events;

import com.malphasos.malphasos.shared.domain.events.Payload;
import java.util.UUID;

/** De qué patrón son y cuántas incertidumbres quedó declarando: cero es que se quitaron todas. */
public record ReferenceStandardUncertaintiesDeclaredPayload(UUID idEquipoPatron, int incertidumbres)
        implements Payload {
}

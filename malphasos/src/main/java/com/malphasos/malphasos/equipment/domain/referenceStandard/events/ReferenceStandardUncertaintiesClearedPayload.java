package com.malphasos.malphasos.equipment.domain.referenceStandard.events;

import com.malphasos.malphasos.shared.domain.events.Payload;
import java.util.UUID;

/** Qué certificado se reemplazó, por cuál, y cuántas incertidumbres se borraron con él. */
public record ReferenceStandardUncertaintiesClearedPayload(
        UUID idEquipoPatron, String certificadoAnterior, String certificadoNuevo, int borradas) implements Payload {
}

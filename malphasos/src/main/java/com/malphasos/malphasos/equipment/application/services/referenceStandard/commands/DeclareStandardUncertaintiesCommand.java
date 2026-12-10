package com.malphasos.malphasos.equipment.application.services.referenceStandard.commands;

import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import java.util.List;
import java.util.UUID;

/** Las incertidumbres del certificado de un equipo patrón: la lista entera. Vacía, las quita todas. */
public record DeclareStandardUncertaintiesCommand(UUID id, List<StandardUncertainty> incertidumbres) {
}

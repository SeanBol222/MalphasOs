package com.malphasos.malphasos.equipment.application.ports.output;

import java.util.Set;
import java.util.UUID;

/**
 * En qué unidades se usa un equipo patrón (V78): las de las verificaciones vigentes y las de los parámetros de
 * calibración vigentes que lo admiten. Es a donde se convierte la incertidumbre que se lee de su certificado.
 */
public interface ReferenceStandardUsagePort {

    Set<UUID> unitsInUse(UUID idPatron);
}

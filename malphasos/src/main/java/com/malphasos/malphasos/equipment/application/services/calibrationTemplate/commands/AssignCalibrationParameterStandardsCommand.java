package com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands;

import java.util.List;
import java.util.UUID;

/** Los patrones de un parámetro de la plantilla de un tipo: la lista entera. Vacía, los quita todos. */
public record AssignCalibrationParameterStandardsCommand(UUID idTipoEquipo, UUID idParametro, List<UUID> patrones) {
}

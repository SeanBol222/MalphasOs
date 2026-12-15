package com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands;

import java.util.List;
import java.util.UUID;

/** Los patrones de un parámetro de una calibración: la lista entera. Vacía, los quita todos. */
public record AssignCalibrationParameterStandardsCommand(UUID idPlantilla, UUID idParametro, List<UUID> patrones) {
}

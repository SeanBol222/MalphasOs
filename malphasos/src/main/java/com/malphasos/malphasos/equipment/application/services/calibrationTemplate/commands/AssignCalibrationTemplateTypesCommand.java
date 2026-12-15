package com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands;

import java.util.List;
import java.util.UUID;

/** Los tipos que se calibran con una calibración (V75): la lista entera, sin repetidos. Vacía, los quita todos. */
public record AssignCalibrationTemplateTypesCommand(UUID idPlantilla, List<UUID> tipos) {
}

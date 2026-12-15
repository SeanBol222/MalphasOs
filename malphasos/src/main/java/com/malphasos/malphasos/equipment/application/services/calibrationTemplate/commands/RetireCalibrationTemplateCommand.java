package com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands;

import java.util.UUID;

/** Retirar una calibración (V75): sus tipos dejan de calibrarse. */
public record RetireCalibrationTemplateCommand(UUID idPlantilla) {
}

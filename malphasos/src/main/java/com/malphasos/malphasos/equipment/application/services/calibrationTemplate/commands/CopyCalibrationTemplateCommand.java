package com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands;

import java.util.UUID;

/** Duplicar una calibración con otro nombre (V75), para cambiarle los puntos. */
public record CopyCalibrationTemplateCommand(UUID idPlantilla, String nombre) {
}

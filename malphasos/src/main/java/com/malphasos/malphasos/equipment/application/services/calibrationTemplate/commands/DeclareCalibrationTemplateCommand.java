package com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import java.util.List;
import java.util.UUID;

/** Una calibración entera: su nombre, su método y sus parámetros. La familia no cambia, y la lista no va vacía. */
public record DeclareCalibrationTemplateCommand(
        UUID idPlantilla, String nombre, String metodo, List<ParameterDraft> parametros) {
}

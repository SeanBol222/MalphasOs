package com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import java.util.List;
import java.util.UUID;

/** La plantilla de calibración de un tipo, entera. Sin parámetros, la retira. */
public record DeclareCalibrationTemplateCommand(UUID idTipoEquipo, String metodo, List<ParameterDraft> parametros) {
}

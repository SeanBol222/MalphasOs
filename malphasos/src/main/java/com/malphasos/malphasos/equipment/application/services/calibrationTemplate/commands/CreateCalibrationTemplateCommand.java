package com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import java.util.List;

/** Una calibración nueva en el catálogo (V75), sin tipos: se le asocian después. */
public record CreateCalibrationTemplateCommand(
        String nombre, CalibrationFamily familia, String metodo, List<ParameterDraft> parametros) {
}

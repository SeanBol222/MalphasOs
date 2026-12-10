package com.malphasos.malphasos.equipment.application.ports.input;

import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.DeclareCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import java.util.UUID;

/** La plantilla de calibración de cada tipo de equipo (V70). */
public interface CalibrationTemplateServicePort {

    /** La del tipo; vacía, sin parámetros, si el tipo no se calibra. */
    CalibrationTemplate templateOf(UUID idTipoEquipo);

    CalibrationTemplate declare(DeclareCalibrationTemplateCommand command);
}

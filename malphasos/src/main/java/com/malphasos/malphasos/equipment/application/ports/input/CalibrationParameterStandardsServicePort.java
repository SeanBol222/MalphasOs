package com.malphasos.malphasos.equipment.application.ports.input;

import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationParameterStandardsCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import java.util.List;
import java.util.UUID;

/** Con qué equipos patrón se calibra cada parámetro de la plantilla de un tipo (V70). */
public interface CalibrationParameterStandardsServicePort {

    /** Los de cada parámetro vigente de la plantilla, en su orden; vacíos si no tiene. */
    List<CalibrationParameterStandards> standardsOf(UUID idTipoEquipo);

    CalibrationParameterStandards assign(AssignCalibrationParameterStandardsCommand command);
}

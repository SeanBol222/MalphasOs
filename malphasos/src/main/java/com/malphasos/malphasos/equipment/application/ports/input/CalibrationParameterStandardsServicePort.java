package com.malphasos.malphasos.equipment.application.ports.input;

import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationParameterStandardsCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import java.util.List;
import java.util.UUID;

/** Con qué equipos patrón se calibra cada parámetro de la plantilla de un tipo (V70). */
public interface CalibrationParameterStandardsServicePort {

    /** Los de cada parámetro vigente de la plantilla, en su orden; vacíos si no tiene. */
    List<CalibrationParameterStandards> standardsOf(UUID idTipoEquipo);

    /**
     * Los de cada parámetro vigente de esta plantilla, ya leída, en su orden: para quien la tiene en la mano y no
     * quiere que se vuelvan a leer el tipo y la plantilla. No comprueba el tipo: quien leyó la plantilla ya lo hizo.
     */
    List<CalibrationParameterStandards> standardsOfTemplate(CalibrationTemplate plantilla);

    CalibrationParameterStandards assign(AssignCalibrationParameterStandardsCommand command);
}

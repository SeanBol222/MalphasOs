package com.malphasos.malphasos.equipment.application.ports.input;

import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateDetail;
import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateSummary;
import com.malphasos.malphasos.equipment.application.model.calibration.EquipmentTypeForCalibration;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationTemplateTypesCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CopyCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CreateCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.DeclareCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.RetireCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import java.util.List;
import java.util.UUID;

/**
 * Las calibraciones del catálogo (V70, compartidas desde V75): se definen una vez y se les asocian tipos.
 *
 * <p>El reporte, la orden y la captura conocen el tipo y no la calibración, y por eso {@link #templateOf} se queda
 * con su firma y su semántica (E9).
 */
public interface CalibrationTemplateServicePort {

    /** La calibración con que se calibra el tipo; la «sin declarar», sin parámetros, si no se calibra. */
    CalibrationTemplate templateOf(UUID idTipoEquipo);

    /** Lo mismo, con los nombres de sus tipos, para la pantalla. */
    CalibrationTemplateDetail detailOfType(UUID idTipoEquipo);

    /** Las vigentes, por familia y por nombre. */
    List<CalibrationTemplateSummary> list();

    /** Una calibración, también retirada. */
    CalibrationTemplateDetail get(UUID idPlantilla);

    CalibrationTemplateDetail create(CreateCalibrationTemplateCommand command);

    CalibrationTemplateDetail declare(DeclareCalibrationTemplateCommand command);

    void retire(RetireCalibrationTemplateCommand command);

    /** La copia, con sus patrones admitidos. */
    CalibrationTemplateDetail copy(CopyCalibrationTemplateCommand command);

    CalibrationTemplateDetail assignTypes(AssignCalibrationTemplateTypesCommand command);

    /** Los tipos vigentes, con su calibración de hoy y sus borradores de calibración abiertos con datos. */
    List<EquipmentTypeForCalibration> typesForAssignment();
}

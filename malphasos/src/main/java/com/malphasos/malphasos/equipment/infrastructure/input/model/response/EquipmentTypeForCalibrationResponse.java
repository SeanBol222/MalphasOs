package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import com.malphasos.malphasos.equipment.application.model.calibration.EquipmentTypeForCalibration;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** Un tipo vigente, para elegir los tipos de una calibración (V75). */
@Schema(name = "EquipmentTypeForCalibrationResponse")
public record EquipmentTypeForCalibrationResponse(
        UUID id,
        String nombre,
        @Schema(description = "La calibración con que se calibra hoy; nula si con ninguna",
                types = {"object", "null"})
        CalibrationRefResponse calibracion,
        @Schema(description = "Borradores de calibración abiertos con datos: con alguno, el tipo no se mueve")
        int borradoresAbiertos) {

    @Schema(name = "EquipmentTypeCalibrationRefResponse")
    public record CalibrationRefResponse(UUID id, String nombre) {
    }

    public static EquipmentTypeForCalibrationResponse from(EquipmentTypeForCalibration tipo) {
        return new EquipmentTypeForCalibrationResponse(
                tipo.id(), tipo.nombre(),
                tipo.calibracion() == null
                        ? null
                        : new CalibrationRefResponse(tipo.calibracion().id(), tipo.calibracion().nombre()),
                tipo.borradoresAbiertos());
    }
}

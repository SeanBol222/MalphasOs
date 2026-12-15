package com.malphasos.malphasos.equipment.domain.exception;

import java.util.UUID;

/** No existe una calibración con ese identificador (V75). */
public class CalibrationTemplateNotFoundException extends RuntimeException {

    public CalibrationTemplateNotFoundException(UUID id) {
        super("No existe una calibracion con el identificador " + id);
    }
}

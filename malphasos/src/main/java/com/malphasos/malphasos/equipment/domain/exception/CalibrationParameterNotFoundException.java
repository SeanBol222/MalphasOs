package com.malphasos.malphasos.equipment.domain.exception;

import java.util.UUID;

/** La plantilla de calibración de ese tipo de equipo no tiene un parámetro vigente con ese identificador. */
public class CalibrationParameterNotFoundException extends RuntimeException {

    public CalibrationParameterNotFoundException(UUID idTipoEquipo, UUID idParametro) {
        super("La plantilla de calibracion del tipo de equipo " + idTipoEquipo
                + " no tiene el parametro " + idParametro);
    }
}

package com.malphasos.malphasos.equipment.domain.exception;

import java.util.UUID;

/** Esa calibración no tiene un parámetro vigente con ese identificador. */
public class CalibrationParameterNotFoundException extends RuntimeException {

    public CalibrationParameterNotFoundException(UUID idPlantilla, UUID idParametro) {
        super("La calibracion " + idPlantilla + " no tiene el parametro " + idParametro);
    }
}

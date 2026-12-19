package com.malphasos.malphasos.equipment.domain.exception;

/**
 * El equipo patrón está retirado y no recibe certificados ni archivos (V77, R10). 409: los datos son válidos, lo que
 * choca es el estado del patrón.
 */
public class ReferenceStandardRetiredException extends RuntimeException {

    public ReferenceStandardRetiredException(String nombre) {
        super("El equipo patron «" + nombre + "» esta retirado: no recibe certificados");
    }
}

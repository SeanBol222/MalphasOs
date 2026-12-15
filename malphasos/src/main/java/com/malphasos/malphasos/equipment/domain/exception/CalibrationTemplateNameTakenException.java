package com.malphasos.malphasos.equipment.domain.exception;

/**
 * Ya hay una calibración vigente con ese nombre, sin contar mayúsculas ni los espacios de los bordes (V75).
 *
 * <p>No es un dato inválido —el nombre está bien escrito— ni algo que no exista: choca con otra, como el nombre
 * de un protocolo. El de una calibración retirada queda libre.
 */
public class CalibrationTemplateNameTakenException extends RuntimeException {

    public CalibrationTemplateNameTakenException(String nombre) {
        super("Ya existe una calibración vigente llamada «" + nombre + "»");
    }
}

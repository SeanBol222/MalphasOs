package com.malphasos.malphasos.equipment.domain.exception;

/** El archivo no es un PDF que se pueda leer: no empieza como un PDF, está vacío, cifrado o roto (V77, R2). */
public class CertificatePdfInvalidException extends RuntimeException {

    public CertificatePdfInvalidException(String motivo) {
        super("El archivo no es un PDF que se pueda leer: " + motivo);
    }
}

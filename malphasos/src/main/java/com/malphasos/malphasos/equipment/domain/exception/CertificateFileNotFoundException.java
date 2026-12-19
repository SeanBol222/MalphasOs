package com.malphasos.malphasos.equipment.domain.exception;

/**
 * Esa huella no es de un PDF de ese patrón: ni su vigente, ni el de un certificado anterior suyo, ni el de una lectura
 * suya (V77, R11). Que exista para otro patrón no cambia nada: por esta ruta no se sirve.
 */
public class CertificateFileNotFoundException extends RuntimeException {

    public CertificateFileNotFoundException(String huella) {
        super("El equipo patrón no tiene el PDF " + huella);
    }
}

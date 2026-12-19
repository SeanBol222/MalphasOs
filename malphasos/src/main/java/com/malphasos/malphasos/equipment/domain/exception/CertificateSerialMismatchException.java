package com.malphasos.malphasos.equipment.domain.exception;

/**
 * La serie que se leyó en el certificado no es la del patrón y nadie dijo que lo comparó (V77, R8): puede ser el
 * certificado de otro aparato.
 */
public class CertificateSerialMismatchException extends RuntimeException {

    public CertificateSerialMismatchException(String leida, String delPatron) {
        super("La serie del certificado (" + (leida == null ? "no se leyo" : leida) + ") no es la del patron ("
                + delPatron + "): hay que confirmarla");
    }
}

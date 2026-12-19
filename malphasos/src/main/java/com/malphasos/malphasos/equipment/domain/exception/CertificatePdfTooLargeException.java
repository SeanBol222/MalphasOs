package com.malphasos.malphasos.equipment.domain.exception;

/** El PDF pasa de 20 MB (V77, R2): 413, como el tope de la subida. */
public class CertificatePdfTooLargeException extends RuntimeException {

    public CertificatePdfTooLargeException() {
        super("El PDF de un certificado pesa como mucho 20 MB");
    }
}

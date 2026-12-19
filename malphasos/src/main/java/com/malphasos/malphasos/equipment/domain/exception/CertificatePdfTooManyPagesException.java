package com.malphasos.malphasos.equipment.domain.exception;

/** El PDF pasa de las páginas que admite un certificado (V77, R2). */
public class CertificatePdfTooManyPagesException extends RuntimeException {

    public CertificatePdfTooManyPagesException(int paginas, int maximo) {
        // Las páginas se dejan de contar pasado el tope: «paginas» dice que lo pasa, no cuántas tiene.
        super("El PDF tiene más de " + maximo + " páginas; un certificado tiene como mucho " + maximo);
    }
}

package com.malphasos.malphasos.equipment.domain.exception;

/** El PDF pasa de las páginas que admite un certificado (V77, R2). */
public class CertificatePdfTooManyPagesException extends RuntimeException {

    public CertificatePdfTooManyPagesException(int paginas, int maximo) {
        super("El PDF tiene " + paginas + " paginas; un certificado tiene como mucho " + maximo);
    }
}

package com.malphasos.malphasos.equipment.application.ports.output;

/** Abre el PDF de un certificado para saber si se puede leer y cuántas páginas tiene (V77, R2). */
public interface CertificatePdfPort {

    /**
     * Las páginas del PDF.
     *
     * @throws com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException si no se puede abrir,
     *     está cifrado o no tiene páginas
     */
    int countPages(byte[] pdf);
}

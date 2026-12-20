package com.malphasos.malphasos.equipment.application.ports.output;

/** Abre el PDF de un certificado para saber si se puede leer y cuántas páginas tiene (V77, R2). */
public interface CertificatePdfPort {

    /**
     * Las páginas del PDF. Uno que se abre sin contraseña se acepta aunque lleve restricciones del dueño —es lo usual
     * en los certificados de laboratorios acreditados—; uno que la pide, no.
     *
     * @throws com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException si no se puede abrir,
     *     pide contraseña para abrirse o no tiene páginas
     * @throws com.malphasos.malphasos.equipment.domain.exception.CertificateInspectionUnavailableException si no se
     *     pudo revisar ahora, y no por el archivo
     */
    int countPages(byte[] pdf);

    /**
     * Una copia en memoria sin las restricciones del dueño, para la API de lectura, que solo admite PDF sin cifrar. Lo
     * que se guarda es el original, con su huella: esta copia no sale de la lectura. Uno sin restricciones se devuelve
     * tal cual.
     *
     * @throws com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException si no se puede hacer
     * @throws com.malphasos.malphasos.equipment.domain.exception.CertificateInspectionUnavailableException si no se
     *     pudo revisar ahora, y no por el archivo
     */
    byte[] withoutRestrictions(byte[] pdf);
}

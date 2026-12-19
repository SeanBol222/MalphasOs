package com.malphasos.malphasos.equipment.application.ports.output;

/**
 * Quien lee el certificado de un patrón con IA (V77, D13). Hay uno que no lee, y es el que hay sin clave y en las
 * pruebas: con él nada sale del servidor.
 */
public interface CertificateReaderPort {

    /** Si este servidor lee certificados: tiene clave. */
    boolean available();
}

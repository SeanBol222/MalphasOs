package com.malphasos.malphasos.equipment.domain.exception;

/**
 * Se pidió leer el certificado y el servidor no tiene con qué: no hay clave (V77, R1). 409: la petición es válida, lo
 * que choca es cómo está instalado el servidor. Se puede subir sin leer.
 */
public class CertificateReaderUnavailableException extends RuntimeException {

    public CertificateReaderUnavailableException() {
        super("Este servidor no lee certificados: se puede subir el PDF y escribir los datos a mano");
    }
}

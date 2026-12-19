package com.malphasos.malphasos.equipment.domain.exception;

import java.util.UUID;

/** La lectura no existe, o es de otro patrón (V77, R7): para quien llama, las dos cosas son la misma. */
public class CertificateReadingNotFoundException extends RuntimeException {

    public CertificateReadingNotFoundException(UUID idLectura) {
        super("El equipo patrón no tiene la lectura de certificado " + idLectura);
    }
}

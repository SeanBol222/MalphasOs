package com.malphasos.malphasos.equipment.domain.exception;

import java.util.UUID;

/** Una lectura se confirma una vez (V77, R7). */
public class CertificateReadingAlreadyConfirmedException extends RuntimeException {

    public CertificateReadingAlreadyConfirmedException(UUID idLectura) {
        super("La lectura de certificado " + idLectura + " ya se confirmó");
    }
}

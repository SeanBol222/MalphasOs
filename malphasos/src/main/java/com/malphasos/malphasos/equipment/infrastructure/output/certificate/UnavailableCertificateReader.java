package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import com.malphasos.malphasos.equipment.application.ports.output.CertificateReaderPort;
import org.springframework.stereotype.Component;

/**
 * El lector que no lee (V77, R1): el que hay sin clave y en las pruebas. Con él nada sale del servidor; se puede subir
 * el PDF y escribir los datos a mano.
 */
@Component
public class UnavailableCertificateReader implements CertificateReaderPort {

    @Override
    public boolean available() {
        return false;
    }
}

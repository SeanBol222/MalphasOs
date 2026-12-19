package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import com.malphasos.malphasos.equipment.application.ports.output.CertificateReaderPort;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction;
import com.malphasos.malphasos.equipment.domain.referenceStandard.UnitOption;
import java.util.List;

/**
 * El lector que no lee (V77, R1): el que hay sin clave y en las pruebas. Con él nada sale del servidor; se puede subir
 * el PDF y escribir los datos a mano. Lo declara {@link CertificateReadingConfig} cuando no hay clave.
 */
public class UnavailableCertificateReader implements CertificateReaderPort {

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public String model() {
        return null;
    }

    /** No se llama: el servicio pregunta antes si hay lector. Si alguien lo llama, que se note. */
    @Override
    public CertificateExtraction read(byte[] pdf, List<UnitOption> unidades) {
        throw new IllegalStateException("Este servidor no lee certificados: no tiene clave");
    }
}

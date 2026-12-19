package com.malphasos.malphasos.equipment.application.ports.output;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction;
import com.malphasos.malphasos.equipment.domain.referenceStandard.UnitOption;
import java.util.List;

/**
 * Quien lee el certificado de un patrón con IA (V77, D13). Hay uno que no lee, y es el que hay sin clave y en las
 * pruebas: con él nada sale del servidor. Lo que sale con el otro es el PDF y la lista de símbolos de unidades; nada de
 * clientes.
 */
public interface CertificateReaderPort {

    /** Si este servidor lee certificados: tiene clave. */
    boolean available();

    /** El modelo con el que lee, para anotarlo en la lectura antes de pedirla. Nulo si no lee. */
    String model();

    /**
     * Lee el PDF y dice lo que encontró, sin decidir nada: la propuesta la arma el servidor.
     *
     * @throws CertificateReaderException si el servicio no responde, se agota el tiempo o la respuesta no cumple la
     *     forma pedida
     */
    CertificateExtraction read(byte[] pdf, List<UnitOption> unidades);
}

package com.malphasos.malphasos.equipment.domain.referenceStandard;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Lo que una persona confirmó de un certificado contra su PDF (V77): lo que queda guardado en la lectura, tal como
 * llegó, para saber después qué se confirmó.
 */
public record ConfirmedCertificate(
        UUID idLectura,
        String certificado,
        String empresaCalibradora,
        LocalDate fechaCalibracion,
        LocalDate vencimientoCertificado,
        String rango,
        String resolucion,
        List<StandardUncertainty> incertidumbres,
        boolean serieConfirmada) {

    public ConfirmedCertificate {
        incertidumbres = incertidumbres == null ? null : List.copyOf(incertidumbres);
    }
}

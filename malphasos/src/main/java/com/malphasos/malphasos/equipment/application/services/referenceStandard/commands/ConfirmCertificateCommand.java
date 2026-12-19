package com.malphasos.malphasos.equipment.application.services.referenceStandard.commands;

import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Confirmar el certificado de un patrón con lo que una persona revisó contra su PDF (V77). Mismo número que el
 * vigente: completa; otro número: renueva.
 *
 * @param sesion el {@code sub} de quien tiene la sesión, o nulo
 */
public record ConfirmCertificateCommand(
        UUID idPatron, UUID idLectura, String certificado, String empresaCalibradora, LocalDate fechaCalibracion,
        LocalDate vencimientoCertificado, String rango, String resolucion, List<StandardUncertainty> incertidumbres,
        boolean serieConfirmada, UUID sesion) {
}

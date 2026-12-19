package com.malphasos.malphasos.equipment.domain.referenceStandard;

import java.time.LocalDate;

/**
 * El certificado que un equipo patrón tenía cuando se cambió por otro de número distinto (V77, 2026-12-19): lo que
 * pasa a sus certificados anteriores. La huella de su PDF es nula si se había escrito a mano.
 */
public record ReplacedCertificate(
        String certificado, String empresaCalibradora, LocalDate fechaCalibracion, LocalDate vencimiento,
        String huellaCertificado) {
}

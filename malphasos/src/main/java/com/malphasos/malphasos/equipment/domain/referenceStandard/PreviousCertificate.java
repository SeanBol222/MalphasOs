package com.malphasos.malphasos.equipment.domain.referenceStandard;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Un certificado que un equipo patrón tuvo antes del vigente (V77, 2026-12-19), movido aquí al renovarlo: no se
 * duplica, porque el vigente sigue en el patrón. Se conserva con su PDF, si lo tenía, y no se borra.
 */
public record PreviousCertificate(
        UUID id, UUID idPatron, String certificado, String empresaCalibradora, LocalDate fechaCalibracion,
        LocalDate vencimiento, String huellaCertificado, Instant reemplazado) {

    public PreviousCertificate {
        Objects.requireNonNull(id, "Un certificado anterior tiene identificador");
        Objects.requireNonNull(idPatron, "Un certificado anterior es de un patrón");
        Objects.requireNonNull(vencimiento, "Un certificado anterior tiene vencimiento");
        Objects.requireNonNull(reemplazado, "Un certificado anterior dice cuándo salió");
        if (certificado == null || certificado.isBlank()) {
            throw new IllegalArgumentException("Un certificado anterior tiene número");
        }
    }

    /** El que acaba de salir de ese patrón, en ese instante. */
    public static PreviousCertificate of(UUID idPatron, ReplacedCertificate saliente, Instant reemplazado) {
        return new PreviousCertificate(UUID.randomUUID(), idPatron, saliente.certificado(),
                saliente.empresaCalibradora(), saliente.fechaCalibracion(), saliente.vencimiento(),
                saliente.huellaCertificado(), reemplazado);
    }
}

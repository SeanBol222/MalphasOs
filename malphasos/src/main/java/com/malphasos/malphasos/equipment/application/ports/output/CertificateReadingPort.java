package com.malphasos.malphasos.equipment.application.ports.output;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;
import java.util.Optional;
import java.util.UUID;

/** Las lecturas de los certificados de los patrones (V77). No se borran. */
public interface CertificateReadingPort {

    /** La guarda entera: nueva, o con lo que cambió. */
    void save(CertificateReading lectura);

    Optional<CertificateReading> findById(UUID id);

    /**
     * La lectura, bloqueando su fila hasta el final de la transacción (R7): de dos confirmaciones a la vez, la segunda
     * espera y la encuentra confirmada.
     */
    Optional<CertificateReading> findByIdForUpdate(UUID id);

    /** Si alguna lectura de ese patrón subió ese PDF. */
    boolean existsForStandardWithFile(UUID idPatron, String huella);
}

package com.malphasos.malphasos.equipment.application.ports.output;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;
import java.time.Instant;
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

    /**
     * Cuántas lecturas con modelo hay desde ese instante, con un candado que dura la transacción: dos subidas a la vez
     * no pasan las dos el tope por hora. Se llama dentro de la transacción que guarda la lectura nueva.
     */
    long lockAndCountReadSince(Instant desde);

    /** La más antigua de las que llevan modelo desde ese instante: de ella sale cuándo se puede volver a leer. */
    Optional<Instant> oldestReadSince(Instant desde);
}

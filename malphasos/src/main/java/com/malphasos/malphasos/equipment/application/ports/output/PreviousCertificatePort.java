package com.malphasos.malphasos.equipment.application.ports.output;

import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Los certificados que cada patrón tuvo antes del vigente (V77). No se borran ni se cambian. */
public interface PreviousCertificatePort {

    void save(PreviousCertificate anterior);

    /** Los de esos patrones, en una consulta, cada lista con el más reciente primero. */
    Map<UUID, List<PreviousCertificate>> findByStandards(Collection<UUID> idsPatron);

    /** Si alguno de los anteriores de ese patrón tiene ese PDF. */
    boolean existsWithFile(UUID idPatron, String huella);
}

package com.malphasos.malphasos.equipment.application.ports.input;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.StandardCertificates;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Los certificados en PDF de los equipos patrón (V77, 2026-12-19). */
public interface StandardCertificateServicePort {

    /**
     * El PDF vigente y los anteriores de cada uno de esos patrones, sin una consulta por patrón: una por lote. Un
     * patrón sin nada no viene en el mapa.
     */
    Map<UUID, StandardCertificates> certificatesOf(Collection<ReferenceStandard> patrones);
}

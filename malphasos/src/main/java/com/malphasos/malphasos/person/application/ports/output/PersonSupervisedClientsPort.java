package com.malphasos.malphasos.person.application.ports.output;

import com.malphasos.malphasos.person.application.model.overview.SupervisedClient;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Qué clientes supervisa cada persona: lo que el listado de personas dice de la gente del cliente, y que es
 * de {@code client} (2026-12-04).
 *
 * <p><b>Lo declara este módulo y lo implementa {@code client}</b>, que ya dependía de este por
 * {@code PersonCommunicationPort}: al revés habría un ciclo. Es la inversión de {@code ClientEquipmentStatsPort}.
 */
public interface PersonSupervisedClientsPort {

    /**
     * Los clientes que supervisa hoy cada persona pedida, por razón social. Una persona que no supervisa
     * ninguno no aparece.
     */
    Map<UUID, List<SupervisedClient>> supervisedBy(Collection<UUID> idsPersonas);
}

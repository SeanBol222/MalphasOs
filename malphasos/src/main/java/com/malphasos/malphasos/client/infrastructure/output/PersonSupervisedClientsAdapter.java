package com.malphasos.malphasos.client.infrastructure.output;

import com.malphasos.malphasos.person.application.model.overview.SupervisedClient;
import com.malphasos.malphasos.person.application.ports.output.PersonSupervisedClientsPort;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Qué clientes supervisa cada persona, para el listado de personas (2026-12-04).
 *
 * <p>Lo pide {@code person} y lo responde este módulo, dueño de {@code supervisor_cliente}. Solo los
 * nombramientos vigentes, como el agregado del cliente; el cliente puede estar retirado, porque la persona
 * sigue nombrada en él y la pantalla lo decía igual cuando lo cruzaba ella.
 */
@Component
@RequiredArgsConstructor
public class PersonSupervisedClientsAdapter implements PersonSupervisedClientsPort {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, List<SupervisedClient>> supervisedBy(Collection<UUID> idsPersonas) {
        Map<UUID, List<SupervisedClient>> porPersona = new LinkedHashMap<>();

        if (idsPersonas == null || idsPersonas.isEmpty()) {
            return porPersona;
        }

        jdbc.query(
                """
                SELECT s.k_identificador, c.k_id_cliente, c.n_razon_social, s.n_cargo
                FROM supervisor_cliente s
                JOIN cliente c ON c.k_id_cliente = s.k_id_cliente
                WHERE s.b_estado_activo AND s.k_identificador IN (:personas)
                ORDER BY translate(lower(c.n_razon_social), 'áéíóúüñ', 'aeiouun'), c.k_id_cliente
                """,
                new MapSqlParameterSource("personas", idsPersonas),
                fila -> {
                    porPersona.computeIfAbsent(fila.getObject("k_identificador", UUID.class), id -> new ArrayList<>())
                            .add(new SupervisedClient(
                                    fila.getObject("k_id_cliente", UUID.class),
                                    fila.getString("n_razon_social"),
                                    fila.getString("n_cargo")));
                });

        return porPersona;
    }
}

package com.malphasos.malphasos.person.application.services.person;

import com.malphasos.malphasos.person.application.model.overview.PersonOverview;
import com.malphasos.malphasos.person.application.model.overview.PersonOverviewQuery;
import com.malphasos.malphasos.person.application.model.overview.SupervisedClient;
import com.malphasos.malphasos.person.application.ports.input.PersonOverviewServicePort;
import com.malphasos.malphasos.person.application.ports.output.PersonOverviewPersistencePort;
import com.malphasos.malphasos.person.application.ports.output.PersonSupervisedClientsPort;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El listado de personas, armado en el servidor (2026-12-04).
 *
 * <p>La página y los conteos por tipo los da la persistencia de este módulo; qué clientes supervisa cada
 * persona lo da {@code client}, y se pregunta solo por las de la página y solo para quien puede leerlos.
 *
 * <p><b>Sin alcance por dueño</b>, como {@code GET /persons}: {@code person.read} la tienen administradores e
 * ingenieros, que leen a todos.
 */
@Service
@RequiredArgsConstructor
public class PersonOverviewService implements PersonOverviewServicePort {

    private final PersonOverviewPersistencePort personOverviewPersistencePort;
    private final PersonSupervisedClientsPort personSupervisedClientsPort;

    @Override
    @Transactional(readOnly = true)
    public PersonOverview list(PersonOverviewQuery consulta) {
        PersonOverview pagina = personOverviewPersistencePort.find(consulta);
        List<PersonOverview.Row> filas = pagina.filas();

        if (consulta.conClientes() && !filas.isEmpty()) {
            Map<UUID, List<SupervisedClient>> suyos = personSupervisedClientsPort.supervisedBy(
                    filas.stream().map(PersonOverview.Row::id).toList());
            filas = filas.stream()
                    .map(fila -> fila.conClientes(suyos.getOrDefault(fila.id(), List.of())))
                    .toList();
        }

        return new PersonOverview(filas, pagina.total(), pagina.pagina(), pagina.tamano(),
                personOverviewPersistencePort.countByType());
    }
}

package com.malphasos.malphasos.client.application.ports.output;

import com.malphasos.malphasos.client.application.model.ClientOverview;
import com.malphasos.malphasos.client.application.model.ClientOverviewQuery;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Las consultas de lectura del listado de clientes. */
public interface ClientOverviewPersistencePort {

    /**
     * Una página, con sedes y ciudades contadas y sin equipos, y cuántos cumplen la búsqueda. La situación
     * de la consulta no la aplica: la decide quien llama con {@code soloEstos}.
     *
     * @param visibles  los clientes que se pueden ver; nulo, todos
     * @param soloEstos además, solo estos; nulo no acota (2026-12-06)
     */
    ClientOverview find(ClientOverviewQuery consulta, Set<UUID> visibles, Set<UUID> soloEstos);

    /**
     * Todos los clientes que cumplen la búsqueda y los filtros, sin página y sin la situación: sobre ellos
     * se cuentan los recuadros (2026-12-06).
     */
    List<UUID> ids(ClientOverviewQuery consulta, Set<UUID> visibles);

    /** Clientes activos y sus sedes abiertas, de los que se pueden ver; nulo, todos. Los equipos van nulos. */
    ClientOverview.Totals totals(Set<UUID> visibles);

    /** A qué cliente pertenece cada área de estos clientes, abiertas o no. */
    Map<UUID, UUID> areasOf(Collection<UUID> idsClientes);

    /** A qué cliente pertenece cada área de los clientes activos que se pueden ver; nulo, todos. */
    Map<UUID, UUID> areasOfActiveClients(Set<UUID> visibles);
}

package com.malphasos.malphasos.client.application.ports.output;

import com.malphasos.malphasos.client.application.model.ClientOverview;
import com.malphasos.malphasos.client.application.model.ClientOverviewQuery;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Las consultas de lectura del listado de clientes. */
public interface ClientOverviewPersistencePort {

    /**
     * Una página, con sedes y ciudades contadas y sin equipos, y cuántos cumplen la búsqueda.
     *
     * @param visibles los clientes que se pueden ver; nulo, todos
     */
    ClientOverview find(ClientOverviewQuery consulta, Set<UUID> visibles);

    /** Clientes activos y sus sedes abiertas, de los que se pueden ver; nulo, todos. Los equipos van nulos. */
    ClientOverview.Totals totals(Set<UUID> visibles);

    /** A qué cliente pertenece cada área de estos clientes, abiertas o no. */
    Map<UUID, UUID> areasOf(Collection<UUID> idsClientes);

    /** A qué cliente pertenece cada área de los clientes activos que se pueden ver; nulo, todos. */
    Map<UUID, UUID> areasOfActiveClients(Set<UUID> visibles);
}

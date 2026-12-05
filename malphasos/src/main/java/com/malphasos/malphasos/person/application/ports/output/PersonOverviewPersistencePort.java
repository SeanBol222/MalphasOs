package com.malphasos.malphasos.person.application.ports.output;

import com.malphasos.malphasos.person.application.model.overview.PersonOverview;
import com.malphasos.malphasos.person.application.model.overview.PersonOverviewQuery;
import com.malphasos.malphasos.person.domain.person.PersonType;
import java.util.Map;

/** La lectura del listado de personas: una página y los conteos por tipo (2026-12-04). */
public interface PersonOverviewPersistencePort {

    /** La página pedida, sin los clientes de cada fila ni los conteos por tipo. */
    PersonOverview find(PersonOverviewQuery consulta);

    /** Cuántas personas hay de cada tipo, activas o no; un tipo sin personas no aparece. */
    Map<PersonType, Long> countByType();
}

package com.malphasos.malphasos.person.application.ports.input;

import com.malphasos.malphasos.person.application.model.overview.PersonOverview;
import com.malphasos.malphasos.person.application.model.overview.PersonOverviewQuery;

/** El listado de personas, buscado, filtrado y paginado en el servidor (2026-12-04). */
public interface PersonOverviewServicePort {

    PersonOverview list(PersonOverviewQuery consulta);
}

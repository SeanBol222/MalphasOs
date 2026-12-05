package com.malphasos.malphasos.client.application.ports.input;

import com.malphasos.malphasos.client.application.model.ClientOverview;
import com.malphasos.malphasos.client.application.model.ClientOverviewQuery;
import com.malphasos.malphasos.shared.application.model.ReadScope;

/** El listado de clientes, paginado, buscado y contado en el servidor (2026-12-04). */
public interface ClientOverviewServicePort {

    ClientOverview list(ClientOverviewQuery consulta, ReadScope alcance);
}

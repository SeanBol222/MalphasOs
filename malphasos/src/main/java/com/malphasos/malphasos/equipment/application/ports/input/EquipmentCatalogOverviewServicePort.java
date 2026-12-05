package com.malphasos.malphasos.equipment.application.ports.input;

import com.malphasos.malphasos.equipment.application.model.catalog.CatalogCounts;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverviewQuery;

/** Las lecturas del catálogo armadas en el servidor: el listado de tipos y los conteos (2026-12-04). */
public interface EquipmentCatalogOverviewServicePort {

    EquipmentTypeOverview listTypes(EquipmentTypeOverviewQuery consulta);

    CatalogCounts counts();
}

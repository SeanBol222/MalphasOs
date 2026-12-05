package com.malphasos.malphasos.equipment.application.ports.input;

import com.malphasos.malphasos.equipment.application.model.catalog.CatalogCounts;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverviewQuery;

/**
 * Las lecturas del catálogo armadas en el servidor: los listados de tipos, equipos y modelos, y los conteos
 * (2026-12-04).
 */
public interface EquipmentCatalogOverviewServicePort {

    EquipmentTypeOverview listTypes(EquipmentTypeOverviewQuery consulta);

    CatalogEquipmentOverview listEquipments(CatalogEquipmentOverviewQuery consulta);

    CatalogModelOverview listModels(CatalogModelOverviewQuery consulta);

    CatalogCounts counts();
}

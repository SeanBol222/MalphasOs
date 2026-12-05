package com.malphasos.malphasos.equipment.application.ports.output;

import com.malphasos.malphasos.equipment.application.model.catalog.CatalogCounts;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverviewQuery;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Las consultas del catálogo para sus listados: qué tipos van en la página y qué se cuenta (2026-12-04). */
public interface EquipmentCatalogOverviewPersistencePort {

    /** Los tipos de la página pedida, en su orden, y cuántos cumplen la búsqueda. */
    EquipmentTypeOverview.Page findTypePage(EquipmentTypeOverviewQuery consulta);

    /** Modelos vigentes y protocolos de cada tipo pedido; uno sin nada no aparece. */
    Map<UUID, EquipmentTypeOverview.Stats> typeStats(Collection<UUID> idsTipos);

    /** La página pedida de equipos del catálogo, con los nombres de su tipo y su marca. */
    CatalogEquipmentOverview findEquipmentPage(CatalogEquipmentOverviewQuery consulta);

    /** La página pedida de modelos del catálogo, con su tipo, su marca y su fabricante por nombre. */
    CatalogModelOverview findModelPage(CatalogModelOverviewQuery consulta);

    CatalogCounts counts();
}

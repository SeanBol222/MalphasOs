package com.malphasos.malphasos.equipment.application.services.catalog;

import com.malphasos.malphasos.equipment.application.model.catalog.CatalogCounts;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverviewQuery;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentCatalogOverviewServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentCatalogOverviewPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentTypePersistencePort;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El listado de tipos de equipo y los conteos del catálogo, armados en el servidor (2026-12-04).
 *
 * <p>Qué tipos van en la página y en qué orden lo decide una consulta SQL; los tipos de la página se
 * leen enteros, como el agregado, porque la pantalla abre desde la fila el panel de sus verificaciones
 * con lo que ya tienen. Lo contado —modelos y protocolos— sale de otra consulta, solo para esos tipos.
 */
@Service
@RequiredArgsConstructor
public class EquipmentCatalogOverviewService implements EquipmentCatalogOverviewServicePort {

    private final EquipmentCatalogOverviewPersistencePort equipmentCatalogOverviewPersistencePort;
    private final EquipmentTypePersistencePort equipmentTypePersistencePort;

    @Override
    @Transactional(readOnly = true)
    public EquipmentTypeOverview listTypes(EquipmentTypeOverviewQuery consulta) {
        EquipmentTypeOverview.Page pagina = equipmentCatalogOverviewPersistencePort.findTypePage(consulta);

        Map<UUID, EquipmentType> tipos = equipmentTypePersistencePort.findAllById(pagina.ids()).stream()
                .collect(Collectors.toMap(EquipmentType::getId, Function.identity()));
        Map<UUID, EquipmentTypeOverview.Stats> cuentas =
                pagina.ids().isEmpty() ? Map.of() : equipmentCatalogOverviewPersistencePort.typeStats(pagina.ids());

        return new EquipmentTypeOverview(
                pagina.ids().stream()
                        .map(tipos::get)
                        .filter(Objects::nonNull)
                        .map(tipo -> {
                            EquipmentTypeOverview.Stats suyas =
                                    cuentas.getOrDefault(tipo.getId(), EquipmentTypeOverview.Stats.NADA);
                            return new EquipmentTypeOverview.Row(
                                    tipo, suyas.modelos(), suyas.pasos(), suyas.primerPaso());
                        })
                        .toList(),
                pagina.total(),
                consulta.pagina(),
                consulta.tamano());
    }

    /** Los equipos del catálogo los arma entera la consulta: son tres campos y dos nombres. */
    @Override
    @Transactional(readOnly = true)
    public CatalogEquipmentOverview listEquipments(CatalogEquipmentOverviewQuery consulta) {
        return equipmentCatalogOverviewPersistencePort.findEquipmentPage(consulta);
    }

    /** Los modelos también los arma entera la consulta: los nombres salen de tres tablas unidas. */
    @Override
    @Transactional(readOnly = true)
    public CatalogModelOverview listModels(CatalogModelOverviewQuery consulta) {
        return equipmentCatalogOverviewPersistencePort.findModelPage(consulta);
    }

    @Override
    @Transactional(readOnly = true)
    public CatalogCounts counts() {
        return equipmentCatalogOverviewPersistencePort.counts();
    }
}

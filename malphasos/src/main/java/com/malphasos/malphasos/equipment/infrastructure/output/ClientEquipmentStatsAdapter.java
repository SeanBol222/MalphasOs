package com.malphasos.malphasos.equipment.infrastructure.output;

import com.malphasos.malphasos.client.application.model.AreaEquipment;
import com.malphasos.malphasos.client.application.ports.output.ClientEquipmentStatsPort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentOverviewPersistencePort;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Responde a {@code client} cuántos equipos hay en cada área (2026-12-04), con el mismo conteo que el
 * resumen por área: equipos en servicio, cuántos quedaron fuera de servicio —desde el 2026-12-06, para los
 * recuadros del listado de clientes— y la fecha del último servicio de alguno.
 */
@Component
@RequiredArgsConstructor
public class ClientEquipmentStatsAdapter implements ClientEquipmentStatsPort {

    private final EquipmentOverviewPersistencePort equipmentOverviewPersistencePort;

    @Override
    @Transactional(readOnly = true)
    public List<AreaEquipment> equipmentByArea(Collection<UUID> idsAreas) {
        // Sin áreas no se pregunta: nulo, para el conteo por área, sería «todas».
        if (idsAreas == null || idsAreas.isEmpty()) {
            return List.of();
        }

        return equipmentOverviewPersistencePort.countByArea(new HashSet<>(idsAreas)).stream()
                .map(area -> new AreaEquipment(
                        area.idArea(), area.equipos(), area.fueraDeServicio(), area.ultimoServicio()))
                .toList();
    }
}

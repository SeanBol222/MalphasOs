package com.malphasos.malphasos.client.application.ports.output;

import com.malphasos.malphasos.client.application.model.AreaEquipment;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Cuántos equipos hay en cada área: lo que el listado de clientes necesita contar y que es de
 * {@code equipment} (2026-12-04).
 *
 * <p><b>Lo declara este módulo y lo implementa {@code equipment}</b>, que ya dependía de este: es la
 * inversión que usan {@code work-order} y {@code report} con {@code WorkOrderReportsPort}. Al revés habría
 * un ciclo.
 */
public interface ClientEquipmentStatsPort {

    /** Una entrada por cada área pedida que tenga equipos en servicio; las demás no aparecen. */
    List<AreaEquipment> equipmentByArea(Collection<UUID> idsAreas);
}

package com.malphasos.malphasos.workorder.application.model;

import com.malphasos.malphasos.workorder.domain.workOrderStandards.WorkOrderStandards;
import java.util.Set;
import java.util.UUID;

/**
 * Los patrones de un tipo de equipo en una orden, con los que se pueden elegir: lo que la pantalla necesita para
 * pintar la lista y las casillas con una sola consulta (lote 2 de calibración, 2026-12-10).
 *
 * @param patrones los que la orden lleva para el tipo
 * @param admitidos los que el catálogo admite para ese tipo en esta orden —los de sus verificaciones y, en una de
 *     calibración, los de los parámetros de su plantilla—; entre ellos se elige
 */
public record WorkOrderStandardsOffer(WorkOrderStandards patrones, Set<UUID> admitidos) {

    public WorkOrderStandardsOffer {
        admitidos = Set.copyOf(admitidos);
    }
}

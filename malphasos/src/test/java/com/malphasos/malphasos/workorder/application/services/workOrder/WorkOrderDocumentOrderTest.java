package com.malphasos.malphasos.workorder.application.services.workOrder;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrderDocument;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * El orden en que el documento de una orden lista sus equipos: por tipo y, dentro de cada tipo, por serie (V68,
 * decidido por el usuario). Ronda completa antes de la versión (2026-12-16): ninguna prueba lo fijaba.
 */
@DisplayName("WorkOrderDocumentComposer: el orden de los equipos del documento")
class WorkOrderDocumentOrderTest {

    private static WorkOrderDocument.Equipo equipo(String tipo, String serie) {
        return new WorkOrderDocument.Equipo(UUID.randomUUID(), "Area", tipo, "Marca", "Modelo", serie, "HV-1", null);
    }

    @Test
    @DisplayName("primero el tipo y despues la serie: la serie «A» de un monitor va despues de la «Z» de una bascula")
    void porTipoYDespuesPorSerie() {
        WorkOrderDocument.Equipo monitorA = equipo("Monitor", "A");
        WorkOrderDocument.Equipo basculaZ = equipo("Bascula", "Z");
        WorkOrderDocument.Equipo basculaB = equipo("Bascula", "B");

        List<WorkOrderDocument.Equipo> ordenados = java.util.stream.Stream.of(monitorA, basculaZ, basculaB)
                .sorted(WorkOrderDocumentComposer.ORDEN_DE_LOS_EQUIPOS)
                .toList();

        assertThat(ordenados).containsExactly(basculaB, basculaZ, monitorA);
    }
}

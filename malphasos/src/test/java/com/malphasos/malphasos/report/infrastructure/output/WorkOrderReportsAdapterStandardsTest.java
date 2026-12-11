package com.malphasos.malphasos.report.infrastructure.output;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.report.application.ports.output.ServiceReportPersistencePort;
import com.malphasos.malphasos.report.application.services.serviceReport.ServiceReportDrafts;
import com.malphasos.malphasos.report.application.services.serviceReport.WorkOrderStandardsDistributor;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Lo que el adaptador lleva del cambio de patrones de una orden a sus borradores (V60, y el lote 2 de calibración). */
@ExtendWith(MockitoExtension.class)
class WorkOrderReportsAdapterStandardsTest {

    private static final UUID ORDEN = UUID.randomUUID();
    private static final UUID TIPO = UUID.randomUUID();

    @Mock private ServiceReportPersistencePort serviceReportPersistencePort;
    @Mock private ServiceReportDrafts serviceReportDrafts;
    @Mock private EventDispatcherPort eventDispatcherPort;
    @Mock private WorkOrderStandardsDistributor workOrderStandardsDistributor;
    @Mock private ClientEquipmentServicePort clientEquipmentServicePort;

    @InjectMocks private WorkOrderReportsAdapter adapter;

    @Test
    @DisplayName("cada borrador del tipo recibe el cambio con el tipo de servicio de la orden, que decide a donde va")
    void pasaElTipoDeServicio() {
        ServiceReport borrador = ServiceReport.open(ORDEN, UUID.randomUUID());
        Set<UUID> puestos = Set.of(UUID.randomUUID());
        when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(borrador));
        when(clientEquipmentServicePort.equipmentTypesOf(List.of(borrador.getIdEquipoCliente())))
                .thenReturn(Map.of(borrador.getIdEquipoCliente(), TIPO));

        adapter.applyStandards(ORDEN, ServiceType.CALIBRACION, TIPO, puestos, Set.of());

        verify(workOrderStandardsDistributor).apply(borrador, TIPO, ServiceType.CALIBRACION, puestos, Set.of());
    }

    @Test
    @DisplayName("un borrador de otro tipo y uno cerrado no reciben nada")
    void soloLosBorradoresDelTipo() {
        ServiceReport deOtroTipo = ServiceReport.open(ORDEN, UUID.randomUUID());
        ServiceReport cerrado = ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, UUID.randomUUID(),
                ReportState.FINALIZADO, null, null, "Hecho", null, null, null, List.of(), null, null, List.of(), null,
                null, LocalDateTime.of(2026, 12, 1, 8, 0), List.of(), List.of(), true, null, false, null, null);
        when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(deOtroTipo, cerrado));
        when(clientEquipmentServicePort.equipmentTypesOf(List.of(deOtroTipo.getIdEquipoCliente())))
                .thenReturn(Map.of(deOtroTipo.getIdEquipoCliente(), UUID.randomUUID()));

        adapter.applyStandards(ORDEN, ServiceType.CALIBRACION, TIPO, Set.of(UUID.randomUUID()), Set.of());

        verify(workOrderStandardsDistributor, never()).apply(any(), any(), any(), any(), any());
        verify(serviceReportPersistencePort, never()).save(any());
        verify(eventDispatcherPort, never()).dispatch(any());
        verify(workOrderStandardsDistributor, never()).apply(eq(cerrado), any(), any(), any(), any());
    }
}

package com.malphasos.malphasos.workorder.application.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.client.application.ports.input.ClientOwnershipPort;
import com.malphasos.malphasos.person.application.model.communication.PersonCommunicationResponse;
import com.malphasos.malphasos.person.application.ports.input.PersonCommunicationPort;
import com.malphasos.malphasos.person.domain.person.PersonType;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.shared.application.ports.output.DocumentImageStorePort;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderServicePort;
import com.malphasos.malphasos.workorder.application.ports.output.WorkOrderApprovalPersistencePort;
import com.malphasos.malphasos.workorder.application.services.approval.ApprovalStart;
import com.malphasos.malphasos.workorder.application.services.approval.WorkOrderApprovalService;
import com.malphasos.malphasos.workorder.application.services.approval.commands.ApproveOnSiteCommand;
import com.malphasos.malphasos.workorder.domain.approval.WorkOrderApproval;
import com.malphasos.malphasos.workorder.domain.workOrder.ExecutionState;
import com.malphasos.malphasos.workorder.domain.workOrder.Periodicity;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La hora de una aprobación es la del reloj de la aplicación, en la zona de la empresa (2026-12-10): con la del
 * servidor, que en un contenedor es UTC, una orden aprobada a las diez de la noche en Bogotá quedaba aprobada al
 * día siguiente.
 */
class WorkOrderApprovalClockTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 7};

    @Test
    @DisplayName("aprobar en sitio a las diez de la noche en Bogotá queda aprobado ese día, no al siguiente")
    void laHoraEsLaDeLaEmpresa() {
        UUID cliente = UUID.randomUUID();
        UUID supervisor = UUID.randomUUID();
        WorkOrder orden = WorkOrder.rehydrate(UUID.randomUUID(), cliente, UUID.randomUUID(), LocalDate.of(2026, 1, 1),
                Periodicity.ANUAL, ServiceType.PREVENTIVO, false, ExecutionState.EJECUTADA, UUID.randomUUID(),
                supervisor, true, null, false);

        WorkOrderServicePort ordenes = mock(WorkOrderServicePort.class);
        WorkOrderApprovalPersistencePort aprobaciones = mock(WorkOrderApprovalPersistencePort.class);
        ClientOwnershipPort duenos = mock(ClientOwnershipPort.class);
        PersonCommunicationPort personas = mock(PersonCommunicationPort.class);
        when(ordenes.findById(any(), any())).thenReturn(orden);
        when(aprobaciones.findActive(orden.getId())).thenReturn(Optional.empty());
        when(aprobaciones.save(any())).thenAnswer(invocacion -> invocacion.getArgument(0));
        when(personas.findById(supervisor)).thenReturn(new PersonCommunicationResponse(supervisor, "1", "Ana", null,
                "Perez", null, PersonType.SUPERVISOR, true, List.of(), List.of()));
        when(duenos.clientsSupervisedBy(supervisor)).thenReturn(Set.of(cliente));

        // 2026-01-02 03:00 UTC es el 1 de enero a las 22:00 en Bogotá.
        Clock reloj = Clock.fixed(Instant.parse("2026-01-02T03:00:00Z"), ZoneId.of("America/Bogota"));
        WorkOrderApprovalService servicio = new WorkOrderApprovalService(aprobaciones, ordenes, duenos, personas,
                null, mock(DocumentImageStorePort.class), mock(EventDispatcherPort.class), new ApprovalStart(""),
                reloj);

        WorkOrderApproval aprobada = servicio.approveOnSite(
                new ApproveOnSiteCommand(orden.getId(), supervisor, PNG, null), ReadScope.unrestricted());

        assertThat(aprobada.getAprobada()).isEqualTo(LocalDateTime.of(2026, 1, 1, 22, 0));
    }
}

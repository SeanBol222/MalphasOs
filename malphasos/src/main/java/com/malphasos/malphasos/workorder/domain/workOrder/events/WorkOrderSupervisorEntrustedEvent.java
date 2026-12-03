package com.malphasos.malphasos.workorder.domain.workOrder.events;

import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.EventMetadata;

/**
 * La orden queda a cargo de un supervisor del cliente (V63): el que la aprueba y el que imprime el informe.
 * Es un hecho aparte de asignarla a un ingeniero, que reparte trabajo de la casa.
 */
public record WorkOrderSupervisorEntrustedEvent(EventMetadata metadata, WorkOrderPayload payload) implements DomainEvent<WorkOrderPayload> {

    public static final String TYPE = "work-order.supervisor-entrusted";
}

package com.malphasos.malphasos.workorder.domain.exception;

import java.util.UUID;

/**
 * La orden no tiene supervisor y lo necesita (V63, 2026-12-03): para empezarla, si su cliente tiene
 * supervisores, y para aprobarla, que solo lo hace el suyo.
 *
 * <p>Un conflicto de estado con código propio, como el del ingeniero: la pantalla tiene que poder decir que lo
 * que falta es escoger al supervisor, y no que la orden está en un estado que no admite la operación.
 */
public class WorkOrderWithoutSupervisorException extends IllegalStateException {

    public WorkOrderWithoutSupervisorException(UUID idOrden, String accion) {
        super("La orden " + idOrden + " no tiene supervisor del cliente: escójalo antes de " + accion);
    }
}

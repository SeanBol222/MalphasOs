package com.malphasos.malphasos.workorder.domain.exception;

import java.util.UUID;

/**
 * Esa persona supervisa al cliente, pero no es el supervisor de la orden: solo la aprueba el suyo (V63,
 * decidido por el usuario el 2026-12-03). Un conflicto y no datos inválidos: la persona y la orden existen.
 */
public class NotWorkOrderSupervisorException extends RuntimeException {

    public NotWorkOrderSupervisorException(UUID idPersona, UUID idOrden) {
        super("La persona " + idPersona + " no es el supervisor de la orden " + idOrden
                + ": solo la aprueba el suyo");
    }
}

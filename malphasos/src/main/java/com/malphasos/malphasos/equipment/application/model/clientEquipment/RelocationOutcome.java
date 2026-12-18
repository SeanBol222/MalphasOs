package com.malphasos.malphasos.equipment.application.model.clientEquipment;

import java.util.List;
import java.util.UUID;

/**
 * Lo que dejó un traslado por lote (2026-12-18): qué equipos quedaron en el área de destino y cuáles no, con
 * el motivo de cada uno.
 *
 * <p>Responde equipo por equipo y no «todo o nada»: un equipo en una orden sin ejecutar no se puede mover, y
 * con «todo o nada» un solo equipo así impediría vaciar el área entera.
 *
 * @param trasladados los que quedaron en el área de destino, en el orden en que se pidieron; incluye los que ya
 *     estaban en ella
 * @param rechazados los que no se movieron, en el orden en que se pidieron
 */
public record RelocationOutcome(List<UUID> trasladados, List<Rejection> rechazados) {

    public RelocationOutcome {
        trasladados = List.copyOf(trasladados);
        rechazados = List.copyOf(rechazados);
    }

    /** Un equipo que no se trasladó, y por qué. */
    public record Rejection(UUID idEquipo, Reason motivo) {
    }

    /** Las reglas del traslado de uno que también rechazan dentro de un lote. */
    public enum Reason {
        /** El equipo no existe. */
        NOT_FOUND,
        /** El equipo es de otro cliente que el área de destino. */
        CROSS_CLIENT,
        /** El equipo está en una orden sin ejecutar (V50). */
        IN_UNEXECUTED_WORK_ORDER
    }
}

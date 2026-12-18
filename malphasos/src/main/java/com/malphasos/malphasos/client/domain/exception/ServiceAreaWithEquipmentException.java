package com.malphasos.malphasos.client.domain.exception;

import java.util.UUID;

/**
 * El área tiene equipos en servicio y no se cierra (2026-12-18, decidido por el usuario).
 *
 * <p>Cerrarla dejaría esos equipos en un sitio donde ya no se opera: ninguno podría entrar en una orden ni
 * trasladarse de allí con las reglas que piden un área abierta. Es un conflicto con el estado del área, no datos
 * inválidos: primero se pasan los equipos a otra área y después se cierra.
 */
public class ServiceAreaWithEquipmentException extends RuntimeException {

    public ServiceAreaWithEquipmentException(UUID idAreaServicio) {
        super("El area de servicio " + idAreaServicio + " tiene equipos activos: pasalos a otra area antes de cerrarla");
    }
}

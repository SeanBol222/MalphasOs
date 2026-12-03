package com.malphasos.malphasos.workorder.application.services.workOrder.commands;

import com.malphasos.malphasos.workorder.domain.workOrder.Periodicity;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Programa un mantenimiento. La orden nace sin ingeniero y sin equipos.
 *
 * <p>El supervisor (V63) puede venir vacío: si el cliente tiene uno, se pone solo; si tiene varios, hay que
 * escoger.
 */
public record ScheduleWorkOrderCommand(
        UUID idCliente,
        UUID idSede,
        LocalDate fechaMantenimiento,
        Periodicity periodicidad,
        ServiceType tipoServicio,
        boolean garantia,
        UUID idSupervisor) {

    /** Sin escoger supervisor. */
    public ScheduleWorkOrderCommand(UUID idCliente, UUID idSede, LocalDate fechaMantenimiento,
            Periodicity periodicidad, ServiceType tipoServicio, boolean garantia) {
        this(idCliente, idSede, fechaMantenimiento, periodicidad, tipoServicio, garantia, null);
    }
}

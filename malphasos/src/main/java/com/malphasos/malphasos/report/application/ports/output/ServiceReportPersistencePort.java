package com.malphasos.malphasos.report.application.ports.output;

import com.malphasos.malphasos.report.application.model.WorkOrderReportProgress;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.application.model.ActiveReportSummary;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Lo que este módulo necesita de su almacén.
 *
 * <p>No declara {@code delete} ni {@code update}, como ningún puerto de este proyecto: retirar es
 * guardar con el estado en falso.
 */
public interface ServiceReportPersistencePort {

    ServiceReport save(ServiceReport reporte);

    Optional<ServiceReport> findById(UUID id);

    /**
     * Bloquea las filas de todos los reportes de la orden de este, hasta el final de la transacción
     * ({@code SELECT … FOR UPDATE}), en el orden de su identificador para que dos escrituras no se esperen la
     * una a la otra. <b>Se llama antes de leer ningún reporte</b>: lo leído antes del bloqueo podría ser la copia
     * vieja que la otra transacción acaba de cambiar. Con un reporte que no existe no bloquea nada.
     *
     * <p>Lo usan la firma del recibido y la sustitución, que cambian reportes cerrados: dos firmas a la vez, o
     * una firma y una sustitución, se ponen en fila y la segunda ve lo que dejó la primera.
     */
    void lockWorkOrderOf(UUID idReporte);

    List<ServiceReport> findByWorkOrder(UUID idOrdenTrabajo);

    List<ServiceReport> findByEquipment(UUID idEquipoCliente);

    /** Los reportes activos de esas órdenes, sin su contenido (V50): son sus equipos. */
    List<ActiveReportSummary> findActiveSummaries(Collection<UUID> idsOrdenes);

    /**
     * Si el equipo tiene un reporte activo en una orden viva sin ejecutar (V50): mientras lo tenga, no se
     * traslada.
     */
    boolean inUnexecutedWorkOrder(UUID idEquipoCliente);

    /** Cuántos reportes tiene el equipo, en cualquier estado y también los retirados (2026-12-05). */
    long countByEquipment(UUID idEquipoCliente);

    /** Si algún reporte, retirado o no, tiene ya ese número: los seis primeros caracteres del id (V28). */
    boolean numberTaken(String numero);

    /** Cuántos equipos con reporte cerrado y en borrador tiene cada orden que tenga alguno vivo. */
    List<WorkOrderReportProgress> progressByWorkOrder();

    /**
     * El reporte vivo de un equipo en una orden, si lo hay.
     *
     * <p>Existe para que el servicio pueda decir «ese equipo ya tiene reporte» en vez de dejar que
     * salte el índice único de la tabla, que daría un conflicto de integridad sin explicar cuál de
     * las dos columnas choca.
     */
    Optional<ServiceReport> findActiveByWorkOrderAndEquipment(UUID idOrdenTrabajo, UUID idEquipoCliente);

    /** Los reportes cerrados, retirados o no, que todavía no tienen su informe congelado (V37). */
    List<ServiceReport> findFinishedWithoutDocument();
}

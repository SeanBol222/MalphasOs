package com.malphasos.malphasos.workorder.application.ports.input;

import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.workorder.application.model.WorkOrderStandardsOffer;
import com.malphasos.malphasos.workorder.application.services.workOrderStandards.commands.AssignWorkOrderStandardsCommand;
import com.malphasos.malphasos.workorder.domain.workOrderStandards.WorkOrderStandards;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Los patrones que una orden lleva a su visita, por tipo de equipo (V60). */
public interface WorkOrderStandardsServicePort {

    /** Los de cada tipo con equipos en la orden, vacíos si no lleva ninguno, si la orden cae en el alcance. */
    List<WorkOrderStandards> standardsOf(UUID idOrdenTrabajo, ReadScope alcance);

    /**
     * Lo mismo, con los patrones entre los que se elige para cada tipo, en una sola consulta y una sola transacción:
     * la orden se lee una vez y su tipo de servicio decide lo admitido de todos los tipos (lote 2, 2026-12-10).
     */
    List<WorkOrderStandardsOffer> standardsWithAdmittedOf(UUID idOrdenTrabajo, ReadScope alcance);

    /**
     * Los patrones que el catálogo admite para ese tipo en esta orden, que son entre los que se elige: los de sus
     * verificaciones y, en una orden de calibración, también los de los parámetros de su plantilla (lote 2,
     * 2026-12-10). Si la orden cae en el alcance.
     */
    Set<UUID> admittedFor(UUID idOrdenTrabajo, UUID idTipoEquipo, ReadScope alcance);

    /**
     * Los que la orden lleva para el tipo de este equipo: los que su reporte recibe al abrirse. Sin
     * restricción: se pide desde un reporte que ya pasó por su lectura acotada.
     */
    Set<UUID> standardsForEquipment(UUID idOrdenTrabajo, UUID idEquipoCliente);

    WorkOrderStandards assign(AssignWorkOrderStandardsCommand command);
}

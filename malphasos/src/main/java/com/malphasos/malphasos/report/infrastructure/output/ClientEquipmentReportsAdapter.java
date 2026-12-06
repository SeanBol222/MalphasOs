package com.malphasos.malphasos.report.infrastructure.output;

import com.malphasos.malphasos.equipment.application.ports.output.ClientEquipmentReportsPort;
import com.malphasos.malphasos.report.application.ports.output.ServiceReportPersistencePort;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contesta a {@code equipment} cuántos reportes tiene una unidad (2026-12-05), para saber si su modelo y su
 * serie se pueden corregir. Pregunta a su propia persistencia, como {@link WorkOrderAttendanceAdapter}.
 */
@Component
@RequiredArgsConstructor
public class ClientEquipmentReportsAdapter implements ClientEquipmentReportsPort {

    private final ServiceReportPersistencePort serviceReportPersistencePort;

    @Override
    @Transactional(readOnly = true)
    public long reportsOf(UUID idEquipoCliente) {
        return serviceReportPersistencePort.countByEquipment(idEquipoCliente);
    }
}

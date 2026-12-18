package com.malphasos.malphasos.equipment.infrastructure.output;

import com.malphasos.malphasos.client.application.ports.output.ServiceAreaEquipmentPort;
import com.malphasos.malphasos.equipment.infrastructure.output.repository.ClientEquipmentRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Responde a {@code client} si un área tiene equipos en servicio, que es lo que decide si se puede cerrar
 * (2026-12-18). Una sola consulta {@code exists} sobre {@code equipo_cliente}: los dados de baja no cuentan.
 */
@Component
@RequiredArgsConstructor
public class ServiceAreaEquipmentAdapter implements ServiceAreaEquipmentPort {

    private final ClientEquipmentRepository clientEquipmentRepository;

    @Override
    @Transactional(readOnly = true)
    public boolean hasActiveEquipment(UUID idAreaServicio) {
        return clientEquipmentRepository.existsByIdAreaServicioAndEstadoActivoTrue(idAreaServicio);
    }
}

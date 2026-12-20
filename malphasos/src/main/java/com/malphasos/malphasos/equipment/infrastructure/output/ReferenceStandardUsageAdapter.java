package com.malphasos.malphasos.equipment.infrastructure.output;

import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardUsagePort;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las unidades en que se usa un patrón (V78), con una consulta: las de sus verificaciones vigentes de tipos vigentes
 * ({@code patron_verificacion}, V60) y las de los parámetros vigentes de calibraciones vigentes que lo admiten
 * ({@code patron_parametro_calibracion}, V70 y V75). Lo retirado no cuenta: ahí ya no se usa.
 */
@Component
@RequiredArgsConstructor
public class ReferenceStandardUsageAdapter implements ReferenceStandardUsagePort {

    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> unitsInUse(UUID idPatron) {
        return new HashSet<>(jdbcTemplate.queryForList(
                """
                SELECT v.k_id_unidad_medida
                  FROM patron_verificacion pv
                  JOIN verificacion_tipo_equipo v ON v.k_id_verificacion = pv.k_id_verificacion
                  JOIN tipo_equipo t ON t.k_id_tipo_equipo = v.k_id_tipo_equipo
                 WHERE pv.k_id_equipo_patron = ? AND v.b_estado_activo AND t.b_estado_activo
                UNION
                SELECT p.k_id_unidad_medida
                  FROM patron_parametro_calibracion pp
                  JOIN parametro_calibracion p ON p.k_id_parametro_calibracion = pp.k_id_parametro_calibracion
                  JOIN plantilla_calibracion c ON c.k_id_plantilla_calibracion = p.k_id_plantilla_calibracion
                 WHERE pp.k_id_equipo_patron = ? AND p.b_estado_activo AND c.b_estado_activo
                """,
                UUID.class, idPatron, idPatron));
    }
}

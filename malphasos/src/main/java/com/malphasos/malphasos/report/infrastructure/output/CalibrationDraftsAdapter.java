package com.malphasos.malphasos.report.infrastructure.output;

import com.malphasos.malphasos.equipment.application.ports.output.CalibrationDraftsPort;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contesta a {@code equipment} cuántos borradores de calibración abiertos con datos tiene cada tipo (V75, E6), para
 * saber si se le puede cambiar la calibración. Una consulta nativa, del reporte a su tipo por la cadena del
 * catálogo: reporte → equipo del cliente → modelo → equipo → tipo.
 *
 * <p>«Con datos» es un reporte {@code BORRADOR}, vigente, cuya sección de calibración tiene algún parámetro
 * ({@code t_contenido->'calibracion'->'parametros'} no vacío): uno con la sección vacía todavía no cita nada.
 */
@Component
@RequiredArgsConstructor
public class CalibrationDraftsAdapter implements CalibrationDraftsPort {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Integer> openDraftsWithDataByType(Collection<UUID> idsTipoEquipo) {
        if (idsTipoEquipo == null || idsTipoEquipo.isEmpty()) {
            return Map.of();
        }

        Map<UUID, Integer> porTipo = new HashMap<>();
        jdbc.query(
                """
                SELECT e.k_id_tipo_equipo, count(*) AS borradores
                FROM reporte_servicio r
                JOIN equipo_cliente ec ON ec.k_id_equipo_cliente = r.k_id_equipo_cliente
                JOIN modelo m ON m.k_id_modelo = ec.k_id_modelo
                JOIN equipo e ON e.k_id_equipo = m.k_id_equipo
                WHERE r.t_estado_reporte = 'BORRADOR' AND r.b_estado_activo
                  AND jsonb_typeof(r.t_contenido -> 'calibracion' -> 'parametros') = 'array'
                  AND jsonb_array_length(r.t_contenido -> 'calibracion' -> 'parametros') > 0
                  AND e.k_id_tipo_equipo IN (:tipos)
                GROUP BY e.k_id_tipo_equipo
                """,
                Map.of("tipos", List.copyOf(idsTipoEquipo)),
                fila -> {
                    porTipo.put(fila.getObject("k_id_tipo_equipo", UUID.class), fila.getInt("borradores"));
                });

        return porTipo;
    }
}

package com.malphasos.malphasos.equipment.infrastructure.output;

import com.malphasos.malphasos.equipment.application.ports.output.CalibrationParameterStandardsPersistencePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Guarda los patrones de cada parámetro de calibración con SQL, como los de cada verificación: es una tabla
 * de dos llaves sin nada más. Sin borrado lógico (V70): un par que sale se borra, y lo que un reporte use
 * quedará en su documento.
 */
@Component
@RequiredArgsConstructor
public class CalibrationParameterStandardsPersistenceAdapter implements CalibrationParameterStandardsPersistencePort {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public CalibrationParameterStandards findByParameter(UUID idParametro) {
        return findByParameters(List.of(idParametro)).getFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CalibrationParameterStandards> findByParameters(Collection<UUID> idsParametro) {
        if (idsParametro.isEmpty()) {
            return List.of();
        }

        Map<UUID, List<UUID>> porParametro = new LinkedHashMap<>();
        idsParametro.forEach(id -> porParametro.put(id, new ArrayList<>()));
        jdbc.query(
                """
                SELECT k_id_parametro_calibracion, k_id_equipo_patron
                FROM patron_parametro_calibracion
                WHERE k_id_parametro_calibracion IN (:ids)
                """,
                Map.of("ids", idsParametro),
                fila -> {
                    porParametro.get(fila.getObject("k_id_parametro_calibracion", UUID.class))
                            .add(fila.getObject("k_id_equipo_patron", UUID.class));
                });

        return porParametro.entrySet().stream()
                .map(entrada -> CalibrationParameterStandards.rehydrate(entrada.getKey(), entrada.getValue()))
                .toList();
    }

    @Override
    @Transactional
    public CalibrationParameterStandards save(CalibrationParameterStandards patrones) {
        UUID parametro = patrones.getIdParametro();
        List<UUID> conservar = List.copyOf(patrones.getPatrones());

        if (conservar.isEmpty()) {
            jdbc.update("DELETE FROM patron_parametro_calibracion WHERE k_id_parametro_calibracion = :parametro",
                    Map.of("parametro", parametro));
        } else {
            jdbc.update(
                    """
                    DELETE FROM patron_parametro_calibracion
                    WHERE k_id_parametro_calibracion = :parametro AND k_id_equipo_patron NOT IN (:conservar)
                    """,
                    Map.of("parametro", parametro, "conservar", conservar));
        }

        for (UUID patron : conservar) {
            jdbc.update(
                    """
                    INSERT INTO patron_parametro_calibracion (k_id_parametro_calibracion, k_id_equipo_patron)
                    VALUES (:parametro, :patron)
                    ON CONFLICT DO NOTHING
                    """,
                    Map.of("parametro", parametro, "patron", patron));
        }

        return findByParameter(parametro);
    }
}

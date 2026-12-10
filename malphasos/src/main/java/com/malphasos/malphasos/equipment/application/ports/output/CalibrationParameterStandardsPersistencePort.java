package com.malphasos.malphasos.equipment.application.ports.output;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Almacén de los patrones de cada parámetro de calibración (V70).
 *
 * <p>Siempre devuelve uno por parámetro pedido, aunque esté vacío: un parámetro sin patrones tiene un
 * conjunto vacío, no «no tiene».
 */
public interface CalibrationParameterStandardsPersistencePort {

    CalibrationParameterStandards findByParameter(UUID idParametro);

    /** Los de varios parámetros en una consulta, en el orden en que se piden. */
    List<CalibrationParameterStandards> findByParameters(Collection<UUID> idsParametro);

    CalibrationParameterStandards save(CalibrationParameterStandards patrones);
}

package com.malphasos.malphasos.equipment.application.ports.output;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Almacén de las calibraciones del catálogo (V70, compartidas desde V75). Cada una se lee con sus parámetros
 * vigentes —lo retirado se queda en la base, pero no es parte de ella— y sus tipos. El puerto no sabe si un tipo
 * existe: eso lo mira el servicio.
 */
public interface CalibrationTemplatePersistencePort {

    /** Una calibración, también retirada. */
    Optional<CalibrationTemplate> findById(UUID idPlantilla);

    /** La calibración vigente con que se calibra el tipo, por la tabla de asociación; vacío si con ninguna. */
    Optional<CalibrationTemplate> findByType(UUID idTipoEquipo);

    /** Las vigentes, en cualquier orden. */
    List<CalibrationTemplate> findAllActive();

    /** La vigente que se llama así, sin mirar mayúsculas ni los espacios de los bordes. */
    Optional<UUID> findActiveIdByName(String nombre);

    /** Guarda la calibración entera, con sus tipos, y devuelve lo que quedó en la base. */
    CalibrationTemplate save(CalibrationTemplate plantilla);
}

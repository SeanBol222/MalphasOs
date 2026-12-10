package com.malphasos.malphasos.equipment.application.ports.output;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import java.util.UUID;

/**
 * Almacén de la plantilla de calibración de cada tipo de equipo (V70).
 *
 * <p>Siempre devuelve una plantilla por tipo, aunque no tenga parámetros: un tipo que no se calibra tiene
 * una vacía, no «no tiene». Y el puerto no sabe si el tipo existe: eso lo mira el servicio.
 */
public interface CalibrationTemplatePersistencePort {

    /** Solo lo vigente: lo retirado se queda en la base, pero no es parte de la plantilla. */
    CalibrationTemplate findByType(UUID idTipoEquipo);

    /** Guarda la plantilla entera y devuelve lo que quedó en la base. */
    CalibrationTemplate save(CalibrationTemplate plantilla);
}

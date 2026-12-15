package com.malphasos.malphasos.equipment.application.ports.output;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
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

    /**
     * La calibración, bloqueando su fila de {@code plantilla_calibracion} hasta el final de la transacción
     * ({@code SELECT … FOR UPDATE}). Toda escritura lee así lo que va a cambiar: dos escrituras a la vez sobre la
     * misma calibración se ponen en fila, y la segunda ve lo que dejó la primera.
     */
    Optional<CalibrationTemplate> findByIdForUpdate(UUID idPlantilla);

    /** De qué calibración es hoy cada tipo que la tiene; los demás no salen. */
    Map<UUID, UUID> ownersOf(Collection<UUID> tipos);

    /**
     * Guarda el nombre, el método y los parámetros, y devuelve lo que quedó en la base. Una calibración nueva nace
     * vigente. <b>No escribe ni sus tipos ni si está vigente</b>: eso es de {@link #saveAssociation}, y así guardar
     * parámetros desde una foto vieja no deshace una retirada ni devuelve un tipo que otra petición movió.
     */
    CalibrationTemplate save(CalibrationTemplate plantilla);

    /**
     * Guarda si está vigente y sus tipos —los suyos que ya no nombra salen; los que nombra pasan a ser suyos—, y
     * devuelve lo que quedó en la base. Solo la usan asociar tipos y retirar, con la calibración bloqueada.
     */
    CalibrationTemplate saveAssociation(CalibrationTemplate plantilla);
}

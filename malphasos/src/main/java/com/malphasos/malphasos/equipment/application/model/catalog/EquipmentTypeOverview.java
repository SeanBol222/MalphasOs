package com.malphasos.malphasos.equipment.application.model.catalog;

import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import java.util.List;
import java.util.UUID;

/**
 * Una página del listado de tipos de equipo, con lo que la tabla dice de cada uno (2026-12-04).
 *
 * <p>Hasta ese día la pantalla pedía los tipos, los 1442 modelos, los 880 equipos del catálogo y los
 * protocolos de cada tipo con su texto entero, y lo cruzaba ella para contar modelos y pasos.
 *
 * @param total cuántos tipos cumplen la búsqueda, no cuántos trae la página
 */
public record EquipmentTypeOverview(List<Row> filas, long total, int pagina, int tamano) {

    public EquipmentTypeOverview {
        filas = List.copyOf(filas);
    }

    /**
     * Un tipo con lo suyo.
     *
     * @param modelos    sus modelos vigentes, por los equipos del catálogo de ese tipo
     * @param pasos      los protocolos que tiene asignados hoy
     * @param primerPaso el nombre del de más prioridad; nulo sin protocolo
     */
    public record Row(EquipmentType tipo, long modelos, int pasos, String primerPaso) {
    }

    /** Lo que se cuenta de un tipo, sin el tipo. */
    public record Stats(long modelos, int pasos, String primerPaso) {

        public static final Stats NADA = new Stats(0, 0, null);
    }

    /** Los identificadores de una página, en su orden, y el total de la búsqueda. */
    public record Page(List<UUID> ids, long total) {

        public Page {
            ids = List.copyOf(ids);
        }
    }
}

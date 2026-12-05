package com.malphasos.malphasos.equipment.application.model.catalog;

import java.util.List;
import java.util.UUID;

/**
 * Una página del listado de equipos del catálogo, cada uno con el nombre de su tipo y de su marca
 * (2026-12-04).
 *
 * <p>Hasta ese día la pantalla pedía los 880 equipos sin nombres, los 247 tipos enteros —con su ficha
 * técnica— y las 534 marcas, y los cruzaba ella solo para nombrar cada fila.
 *
 * @param total cuántos equipos cumplen la búsqueda, no cuántos trae la página
 */
public record CatalogEquipmentOverview(List<Row> filas, long total, int pagina, int tamano) {

    public CatalogEquipmentOverview {
        filas = List.copyOf(filas);
    }

    /** Un equipo del catálogo: un tipo de una marca. */
    public record Row(UUID id, UUID idTipoEquipo, String tipo, UUID idMarca, String marca, boolean estadoActivo) {
    }
}

package com.malphasos.malphasos.equipment.application.model.catalog;

import java.util.List;
import java.util.UUID;

/**
 * Una página del listado de modelos del catálogo, cada uno con su tipo, su marca y su fabricante por
 * nombre (2026-12-04).
 *
 * <p>Hasta ese día la pantalla pedía los 1442 modelos enteros —con su ficha técnica—, los 880 equipos del
 * catálogo, los 247 tipos enteros, las 534 marcas y los 534 fabricantes —más de un mega— y los cruzaba en
 * cadena para nombrar cada fila.
 *
 * @param total cuántos modelos cumplen la búsqueda, no cuántos trae la página
 */
public record CatalogModelOverview(List<Row> filas, long total, int pagina, int tamano) {

    public CatalogModelOverview {
        filas = List.copyOf(filas);
    }

    /**
     * Un modelo: de un equipo del catálogo —un tipo de una marca— y de un fabricante.
     *
     * @param invima nulo si no tiene registro
     */
    public record Row(
            UUID id,
            String nombre,
            UUID idEquipo,
            String tipo,
            String marca,
            UUID idFabricante,
            String fabricante,
            String invima,
            boolean estadoActivo) {
    }
}

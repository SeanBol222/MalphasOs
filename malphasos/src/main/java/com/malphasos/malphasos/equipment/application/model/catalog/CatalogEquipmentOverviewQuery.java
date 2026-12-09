package com.malphasos.malphasos.equipment.application.model.catalog;

import java.util.UUID;

/**
 * Lo que se le pide al listado de equipos del catálogo: qué buscar, en qué sentido y qué página
 * (2026-12-04).
 *
 * <p>La página empieza en cero y su tamaño se acota a [1, 100], como en los demás listados.
 *
 * @param texto       cada palabra tiene que estar en el nombre del tipo o en el de la marca, sin distinguir
 *                    mayúsculas ni tildes; nulo no filtra
 * @param descendente de la Z a la A; si no, de la A a la Z
 * @param idTipo      solo los de ese tipo; nulo no filtra (2026-12-06)
 * @param idMarca     solo los de esa marca; nulo no filtra (2026-12-06)
 * @param retirados   true, solo los retirados; false, solo los activos; nulo, los dos (2026-12-06)
 */
public record CatalogEquipmentOverviewQuery(
        String texto, boolean descendente, UUID idTipo, UUID idMarca, Boolean retirados, int pagina, int tamano) {

    public static final int TAMANO_POR_DEFECTO = 15;
    public static final int TAMANO_MAXIMO = 100;

    public CatalogEquipmentOverviewQuery {
        texto = texto == null || texto.isBlank() ? null : texto.strip();
        pagina = Math.max(pagina, 0);
        tamano = Math.clamp(tamano, 1, TAMANO_MAXIMO);
    }

    /** Sin filtros: la búsqueda de antes del 2026-12-06. */
    public CatalogEquipmentOverviewQuery(String texto, boolean descendente, int pagina, int tamano) {
        this(texto, descendente, null, null, null, pagina, tamano);
    }
}

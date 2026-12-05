package com.malphasos.malphasos.equipment.application.model.catalog;

/**
 * Lo que se le pide al listado de modelos del catálogo: qué buscar, en qué sentido y qué página
 * (2026-12-04).
 *
 * <p>La página empieza en cero y su tamaño se acota a [1, 100], como en los demás listados.
 *
 * @param texto       cada palabra tiene que estar en el nombre del modelo, su tipo, su marca, su fabricante o
 *                    su registro INVIMA, sin distinguir mayúsculas ni tildes; nulo no filtra
 * @param descendente de la Z a la A; si no, de la A a la Z
 */
public record CatalogModelOverviewQuery(String texto, boolean descendente, int pagina, int tamano) {

    public static final int TAMANO_POR_DEFECTO = 15;
    public static final int TAMANO_MAXIMO = 100;

    public CatalogModelOverviewQuery {
        texto = texto == null || texto.isBlank() ? null : texto.strip();
        pagina = Math.max(pagina, 0);
        tamano = Math.clamp(tamano, 1, TAMANO_MAXIMO);
    }
}

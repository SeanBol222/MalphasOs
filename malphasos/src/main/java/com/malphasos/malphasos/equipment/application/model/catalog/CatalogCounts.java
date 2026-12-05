package com.malphasos.malphasos.equipment.application.model.catalog;

/**
 * Cuántas piezas vigentes tiene el catálogo, para las pestañas (2026-12-04).
 *
 * <p>Hasta ese día las pestañas pedían las siete listas enteras —1,7 MB— para contarlas en el navegador.
 */
public record CatalogCounts(
        long tipos, long marcas, long fabricantes, long equipos, long modelos, long protocolos, long patrones) {
}

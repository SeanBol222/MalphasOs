package com.malphasos.malphasos.client.application.model;

import java.util.UUID;

/**
 * Lo que se le pide al listado de clientes: qué buscar, cuáles y qué página (2026-12-04).
 *
 * <p>La página empieza en cero y su tamaño se acota a [1, 100], como en el listado de equipos.
 *
 * @param texto      se busca en la razón social, la sigla y el documento, sin distinguir mayúsculas ni
 *                   tildes; nulo no filtra
 * @param retirados  {@code false} lista los activos; {@code true}, los retirados
 * @param conEquipos si cada fila y los totales cuentan los equipos: solo para quien puede leerlos
 * @param idCiudad   solo los que tienen una sede abierta en esa ciudad; nulo no filtra (2026-12-06)
 * @param idSupervisor solo los que supervisa esa persona; nulo no filtra (2026-12-06)
 * @param situacion  solo los que están así por sus equipos; nulo no filtra, y sin {@code conEquipos} no se
 *                   aplica, porque se deduce de los equipos (2026-12-06)
 */
public record ClientOverviewQuery(
        String texto,
        boolean retirados,
        boolean conEquipos,
        UUID idCiudad,
        UUID idSupervisor,
        ClientSituation situacion,
        int pagina,
        int tamano) {

    public static final int TAMANO_POR_DEFECTO = 15;
    public static final int TAMANO_MAXIMO = 100;

    public ClientOverviewQuery {
        texto = texto == null || texto.isBlank() ? null : texto.strip();
        situacion = conEquipos ? situacion : null;
        pagina = Math.max(pagina, 0);
        tamano = Math.clamp(tamano, 1, TAMANO_MAXIMO);
    }

    /** Sin ciudad, supervisor ni situación: la búsqueda de antes del 2026-12-06. */
    public ClientOverviewQuery(String texto, boolean retirados, boolean conEquipos, int pagina, int tamano) {
        this(texto, retirados, conEquipos, null, null, null, pagina, tamano);
    }
}

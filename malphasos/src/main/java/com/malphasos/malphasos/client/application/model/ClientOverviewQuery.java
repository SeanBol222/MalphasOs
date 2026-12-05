package com.malphasos.malphasos.client.application.model;

/**
 * Lo que se le pide al listado de clientes: qué buscar, cuáles y qué página (2026-12-04).
 *
 * <p>La página empieza en cero y su tamaño se acota a [1, 100], como en el listado de equipos.
 *
 * @param texto      se busca en la razón social, la sigla y el documento, sin distinguir mayúsculas ni
 *                   tildes; nulo no filtra
 * @param retirados  {@code false} lista los activos; {@code true}, los retirados
 * @param conEquipos si cada fila y los totales cuentan los equipos: solo para quien puede leerlos
 */
public record ClientOverviewQuery(String texto, boolean retirados, boolean conEquipos, int pagina, int tamano) {

    public static final int TAMANO_POR_DEFECTO = 15;
    public static final int TAMANO_MAXIMO = 100;

    public ClientOverviewQuery {
        texto = texto == null || texto.isBlank() ? null : texto.strip();
        pagina = Math.max(pagina, 0);
        tamano = Math.clamp(tamano, 1, TAMANO_MAXIMO);
    }
}

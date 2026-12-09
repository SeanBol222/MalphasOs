package com.malphasos.malphasos.client.application.model;

/**
 * Cómo está un cliente por sus equipos, para los recuadros del listado de clientes (2026-12-06, pedido por el
 * usuario). No es un dato guardado: se deduce de los equipos en servicio de sus áreas.
 */
public enum ClientSituation {

    /** Al menos uno de sus equipos quedó fuera de servicio en su último servicio. */
    FUERA_DE_SERVICIO,

    /** Tiene equipos, y ninguno tuvo servicio en el último año. */
    SIN_SERVICIO_UN_ANIO,

    /** No tiene ningún equipo en servicio. */
    SIN_EQUIPOS
}

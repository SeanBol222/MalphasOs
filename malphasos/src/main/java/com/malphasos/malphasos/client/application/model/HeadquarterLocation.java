package com.malphasos.malphasos.client.application.model;

import java.util.UUID;

/**
 * Dónde está una sede, en palabras: la sede y su cliente.
 *
 * <p>Es lo que el listado de órdenes necesita para pintar «Clínica del Norte · Sede principal» en cada
 * fila sin pedir el agregado de cada sede. Hermano de {@link ServiceAreaLocation}, un nivel más arriba.
 */
public record HeadquarterLocation(
        UUID idSede,
        String sede,
        UUID idCliente,
        String cliente) {
}

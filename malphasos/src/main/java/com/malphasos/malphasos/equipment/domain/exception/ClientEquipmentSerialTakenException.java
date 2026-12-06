package com.malphasos.malphasos.equipment.domain.exception;

/**
 * La serie que se quiere poner ya la tiene otra unidad del mismo modelo (2026-12-05). Lo prohíbe el índice
 * {@code UQ_equipo_cliente_serie_por_modelo}; el servicio lo comprueba antes para decirlo con su código, en vez
 * de un conflicto de integridad genérico.
 */
public class ClientEquipmentSerialTakenException extends RuntimeException {

    public ClientEquipmentSerialTakenException(String serie) {
        super("Ya hay una unidad de ese modelo con la serie " + serie);
    }
}

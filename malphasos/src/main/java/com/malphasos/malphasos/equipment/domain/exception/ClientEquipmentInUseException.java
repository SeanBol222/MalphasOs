package com.malphasos.malphasos.equipment.domain.exception;

import java.util.UUID;

/**
 * Se intentó corregir el modelo o la serie de una unidad que ya citan otros registros (2026-12-05): un
 * reporte, su foto o una intervención externa, aunque esté retirada. Decidido por el usuario: entonces se da
 * de baja y se registra de nuevo.
 *
 * <p>Como {@link RelocationDuringWorkOrderException}, no extiende {@code IllegalArgumentException}: los datos
 * son válidos y lo que choca es el estado de la unidad. Sale como 409 con código propio.
 */
public class ClientEquipmentInUseException extends RuntimeException {

    public ClientEquipmentInUseException(UUID idUnidad) {
        super("La unidad " + idUnidad + " ya tiene reportes, foto o historia adicional: su modelo y su serie no"
                + " se corrigen; si estan mal, se da de baja y se registra de nuevo");
    }
}

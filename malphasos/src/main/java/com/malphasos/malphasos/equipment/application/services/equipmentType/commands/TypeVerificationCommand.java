package com.malphasos.malphasos.equipment.application.services.equipmentType.commands;

import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationMode;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Una de las cosas que se verifican en un tipo de equipo, tal como llega desde fuera.
 *
 * <p>La magnitud y la unidad llegan <b>por identificador</b>, como toda referencia que cruza un
 * agregado. Que la unidad pertenezca a la magnitud lo comprueba el servicio antes de guardar, para que
 * el llamante reciba «esa unidad no es de esa magnitud» en vez de un conflicto de integridad genérico
 * — desde {@code V48} el esquema solo guarda la unidad, y la magnitud es la suya.
 *
 * <p>Sin identificador propio, por lo mismo que {@link VerificationPointCommand}: se manda la lista
 * entera y las anteriores se retiran.
 *
 * <p>Sin {@code cantidadDatos} desde el 2026-12-14 ({@code V74}, decidido por el usuario): en cada punto se
 * toma una lectura, y los puntos van en el orden de la lista, con valores repetidos si hacen falta.
 */
public record TypeVerificationCommand(
        UUID magnitudId,
        UUID unidadId,
        VerificationMode modalidad,
        List<VerificationPointCommand> puntos,
        BigDecimal tolerancia) {

    /** Sin tolerancia: la forma de antes de V26. */
    public TypeVerificationCommand(
            UUID magnitudId,
            UUID unidadId,
            VerificationMode modalidad,
            List<VerificationPointCommand> puntos) {
        this(magnitudId, unidadId, modalidad, puntos, null);
    }
}

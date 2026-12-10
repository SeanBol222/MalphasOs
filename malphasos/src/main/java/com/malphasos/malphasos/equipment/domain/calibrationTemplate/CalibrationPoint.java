package com.malphasos.malphasos.equipment.domain.calibrationTemplate;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Un punto de una prueba: su valor nominal o el nombre de su posición —uno de los dos— y su error máximo
 * permitido, absoluto y en la unidad del parámetro.
 *
 * @param empInterpolado la † de la maqueta de la pipeta: el editor calculó el error por interpolación, y
 *                       se guarda el valor junto con la marca
 */
public record CalibrationPoint(
        UUID id, int orden, BigDecimal valor, String posicion, BigDecimal emp, boolean empInterpolado) {
}

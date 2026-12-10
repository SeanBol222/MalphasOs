package com.malphasos.malphasos.equipment.domain.calibrationTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Una prueba de un parámetro: su forma, cuántas lecturas se toman por punto y, en la de posiciones, la
 * carga, que es una sola para todas las posiciones.
 */
public record CalibrationTest(
        UUID id, CalibrationShape forma, int repeticiones, BigDecimal carga, List<CalibrationPoint> puntos) {

    public CalibrationTest {
        puntos = List.copyOf(puntos);
    }
}

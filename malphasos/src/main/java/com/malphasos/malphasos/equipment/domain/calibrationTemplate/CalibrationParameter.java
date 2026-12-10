package com.malphasos.malphasos.equipment.domain.calibrationTemplate;

import java.util.List;
import java.util.UUID;

/**
 * Un parámetro de la plantilla: un bloque del informe, como la presión no invasiva de un monitor.
 *
 * @param resolucionEnCero si la resolución del equipo entra dos veces en el presupuesto de incertidumbre
 *                         —la lectura y el cero—, como en una báscula
 */
public record CalibrationParameter(
        UUID id, String nombre, UUID idUnidad, int orden, boolean resolucionEnCero, List<CalibrationTest> pruebas) {

    public CalibrationParameter {
        pruebas = List.copyOf(pruebas);
    }
}

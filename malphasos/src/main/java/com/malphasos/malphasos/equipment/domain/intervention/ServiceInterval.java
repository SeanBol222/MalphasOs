package com.malphasos.malphasos.equipment.domain.intervention;

import java.time.LocalDate;
import java.util.Map;

/**
 * Cada cuánto vuelve un servicio, según la periodicidad de su orden, y cuándo toca el siguiente
 * (2026-12-05).
 *
 * <p>Vivía en el informe de {@code report}, que imprime el próximo servicio desde el 2026-10-17. Se mudó
 * aquí cuando la hoja de vida empezó a decirlo también, para que los dos documentos no puedan dar fechas
 * distintas para el mismo equipo: {@code report} depende de {@code equipment} y lo usa, y al revés no se
 * podría. La periodicidad llega como texto porque su enumerado es de {@code work-order}, que depende de este
 * módulo.
 */
public final class ServiceInterval {

    /** Los meses de cada periodicidad de una orden. */
    public static final Map<String, Integer> MESES = Map.of(
            "MENSUAL", 1, "TRIMESTRAL", 3, "SEMESTRAL", 6, "ANUAL", 12);

    private ServiceInterval() {
    }

    /**
     * El día del próximo servicio: el del servicio más la periodicidad, en meses de calendario. El 31 de
     * agosto más seis meses es el último día de febrero, no el 3 de marzo. Nulo si falta la fecha o la
     * periodicidad no es ninguna de las cuatro.
     */
    public static LocalDate next(LocalDate fecha, String periodicidad) {
        Integer meses = periodicidad == null ? null : MESES.get(periodicidad);

        return fecha == null || meses == null ? null : fecha.plusMonths(meses);
    }
}

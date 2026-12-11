package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Lo que se midió en un punto de la plantilla de calibración: sus lecturas y, en un punto libre, la lectura del
 * patrón.
 *
 * <p>El punto se identifica por el de la plantilla. <b>No guarda su valor nominal ni su EMP</b>: se leen de
 * la plantilla en un borrador y del documento congelado en un reporte cerrado, como la tolerancia de una
 * verificación. Lo que sí guarda es lo medido, que es lo único que el reporte sabe por sí mismo.
 *
 * <p><b>La lectura del patrón es una por punto</b> (V71, decidido por el usuario el 2026-12-10): en una
 * calibración por comparación —un termohigrómetro, un termómetro de nevera— nadie fija el valor, y el equipo se
 * compara contra lo que marca el patrón en ese momento. Solo la llevan los puntos libres, los que no tienen
 * nominal ni posición; que el punto la admita lo dicen la plantilla y quien la tiene delante, no este registro.
 * Un punto puede llevar solo la lectura del patrón: el ingeniero la anota antes que las del equipo.
 *
 * @param idPunto el punto de la plantilla; si la plantilla cambió y ese punto ya no existe, el reporte lo
 *     sabe y lo dice ({@code obsoleto}) en vez de calcular sobre un punto ajeno
 * @param lecturaPatron {@code p}, lo que marcó el patrón en un punto libre; nula si el punto tiene nominal o
 *     posición, o mientras no se anote. Puede ser negativa, como cualquier lectura
 * @param lecturas lo que marcó el equipo, numeradas desde 1 y sin huecos; vacía si todavía no hay ninguna
 */
public record PointRecord(UUID idPunto, BigDecimal lecturaPatron, List<PointReading> lecturas) {

    public PointRecord {
        if (idPunto == null) {
            throw new IllegalArgumentException("Las lecturas de un punto dicen de qué punto de la plantilla son");
        }
        lecturaPatron = AmbientConditions.normalizar(lecturaPatron, "la lectura del patrón");
        lecturas = lecturas == null ? List.of()
                : lecturas.stream().sorted(Comparator.comparingInt(PointReading::secuencia)).toList();
        if (lecturaPatron == null && lecturas.isEmpty()) {
            throw new IllegalArgumentException(
                    "Un punto registrado necesita la lectura del patrón o al menos una lectura del equipo");
        }

        Set<Integer> vistas = new HashSet<>();
        for (PointReading lectura : lecturas) {
            if (!vistas.add(lectura.secuencia())) {
                throw new IllegalArgumentException(
                        "La lectura número " + lectura.secuencia() + " del punto " + idPunto + " está dos veces");
            }
        }
    }

    /** Los valores en el orden de su número. */
    public List<BigDecimal> valores() {
        return lecturas.stream().map(PointReading::valor).toList();
    }

    /**
     * Si dice lo mismo que otro: el mismo punto, la misma lectura del patrón y las mismas lecturas, los números por
     * su valor.
     */
    public boolean diceLoMismoQue(PointRecord otro) {
        return idPunto.equals(otro.idPunto)
                && (lecturaPatron == null ? otro.lecturaPatron == null
                        : otro.lecturaPatron != null && lecturaPatron.compareTo(otro.lecturaPatron) == 0)
                && lecturas.equals(otro.lecturas);
    }
}

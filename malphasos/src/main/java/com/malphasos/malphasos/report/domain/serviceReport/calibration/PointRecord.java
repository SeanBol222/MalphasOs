package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Lo que se midió en un punto de la plantilla de calibración: sus lecturas y, en un punto libre, lo que marcó el
 * patrón.
 *
 * <p>El punto se identifica por el de la plantilla. <b>No guarda su valor nominal ni su EMP</b>: se leen de
 * la plantilla en un borrador y del documento congelado en un reporte cerrado, como la tolerancia de una
 * verificación. Lo que sí guarda es lo medido, que es lo único que el reporte sabe por sí mismo.
 *
 * <p><b>Lo que marca el patrón se lee de dos maneras</b>, según la prueba. En una calibración por comparación —un
 * termohigrómetro, un termómetro de nevera— nadie fija el valor, y el equipo se compara contra lo que marca el patrón
 * en ese momento: en la exactitud, <b>una lectura del patrón por punto</b> (V71, decidido por el usuario el
 * 2026-12-10); en la repetibilidad, <b>una en cada toma</b>, al lado de la del equipo (decidido por el usuario el
 * 2026-12-15, que corrige para la repetibilidad la de V71): el medio se mueve entre una toma y otra, y comparar diez
 * lecturas del equipo contra una sola del patrón mete ese movimiento en el error. Solo las llevan los puntos libres, los
 * que no tienen nominal ni posición; qué admite cada punto lo dicen la plantilla y quien la tiene delante
 * ({@link CalibrationSnapshot.Test}), no este registro.
 *
 * <p>La lectura del patrón de una toma va en {@code lecturasPatron} y no dentro de {@link PointReading} porque una
 * toma a medias —solo el patrón, o solo el equipo— se tiene que poder guardar: el ingeniero anota las dos columnas en
 * el orden en que las lee. La pareja de una toma es la misma {@code secuencia} en las dos listas.
 *
 * @param idPunto el punto de la plantilla; si la plantilla cambió y ese punto ya no existe, el reporte lo
 *     sabe y lo dice ({@code obsoleto}) en vez de calcular sobre un punto ajeno
 * @param lecturaPatron {@code p}, lo que marcó el patrón en un punto libre de una sola lectura; nula en los demás o
 *     mientras no se anote. Puede ser negativa, como cualquier lectura
 * @param lecturas lo que marcó el equipo, por su número de toma; vacía si todavía no hay ninguna
 * @param lecturasPatron lo que marcó el patrón en cada toma de un punto libre de repetibilidad, por su número de toma;
 *     vacía en los demás o mientras no se anote ninguna
 */
public record PointRecord(
        UUID idPunto, BigDecimal lecturaPatron, List<PointReading> lecturas, List<PointReading> lecturasPatron) {

    public PointRecord {
        if (idPunto == null) {
            throw new IllegalArgumentException("Las lecturas de un punto dicen de qué punto de la plantilla son");
        }
        lecturaPatron = AmbientConditions.normalizar(lecturaPatron, "la lectura del patrón");
        lecturas = ordenadas(lecturas);
        lecturasPatron = ordenadas(lecturasPatron);
        if (lecturaPatron == null && lecturas.isEmpty() && lecturasPatron.isEmpty()) {
            throw new IllegalArgumentException(
                    "Un punto registrado necesita la lectura del patrón o al menos una lectura del equipo o del"
                            + " patrón");
        }

        sinRepetir(idPunto, lecturas, "La lectura número ");
        sinRepetir(idPunto, lecturasPatron, "La lectura del patrón número ");
    }

    /** Sin lecturas del patrón por toma: la forma de todo punto de exactitud, de posiciones o con nominal. */
    public PointRecord(UUID idPunto, BigDecimal lecturaPatron, List<PointReading> lecturas) {
        this(idPunto, lecturaPatron, lecturas, List.of());
    }

    /** Los valores en el orden de su número. */
    public List<BigDecimal> valores() {
        return lecturas.stream().map(PointReading::valor).toList();
    }

    /**
     * Si dice lo mismo que otro: el mismo punto, la misma lectura del patrón y las mismas lecturas del equipo y del
     * patrón, los números por su valor.
     */
    public boolean diceLoMismoQue(PointRecord otro) {
        return idPunto.equals(otro.idPunto)
                && (lecturaPatron == null ? otro.lecturaPatron == null
                        : otro.lecturaPatron != null && lecturaPatron.compareTo(otro.lecturaPatron) == 0)
                && lecturas.equals(otro.lecturas)
                && lecturasPatron.equals(otro.lecturasPatron);
    }

    private static List<PointReading> ordenadas(List<PointReading> lecturas) {
        return lecturas == null ? List.of()
                : lecturas.stream().sorted(Comparator.comparingInt(PointReading::secuencia)).toList();
    }

    private static void sinRepetir(UUID idPunto, List<PointReading> lecturas, String cual) {
        Set<Integer> vistas = new HashSet<>();
        for (PointReading lectura : lecturas) {
            if (!vistas.add(lectura.secuencia())) {
                throw new IllegalArgumentException(cual + lectura.secuencia() + " del punto " + idPunto
                        + " está dos veces");
            }
        }
    }
}

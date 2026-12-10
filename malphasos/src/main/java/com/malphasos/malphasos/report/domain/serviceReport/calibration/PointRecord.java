package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Lo que se midió en un punto de la plantilla de calibración: sus lecturas y, si el parámetro usó varios
 * patrones, con cuál se tomaron.
 *
 * <p>El punto se identifica por el de la plantilla. <b>No guarda su valor nominal ni su EMP</b>: se leen de
 * la plantilla en un borrador y del documento congelado en un reporte cerrado, como la tolerancia de una
 * verificación. Lo que sí guarda es lo medido, que es lo único que el reporte sabe por sí mismo.
 *
 * @param idPunto el punto de la plantilla; si la plantilla cambió y ese punto ya no existe, el reporte lo
 *     sabe y lo dice ({@code obsoleto}) en vez de calcular sobre un punto ajeno
 * @param idPatron el patrón con el que se tomó, de los copiados al parámetro; nulo si no se dijo, y
 *     entonces cuenta el de mayor incertidumbre típica
 * @param lecturas lo que marcó el equipo, numeradas desde 1 y sin huecos
 */
public record PointRecord(UUID idPunto, UUID idPatron, List<PointReading> lecturas) {

    public PointRecord {
        if (idPunto == null) {
            throw new IllegalArgumentException("Las lecturas de un punto dicen de que punto de la plantilla son");
        }
        if (lecturas == null || lecturas.isEmpty()) {
            throw new IllegalArgumentException("Un punto registrado necesita al menos una lectura");
        }
        lecturas = lecturas.stream().sorted(Comparator.comparingInt(PointReading::secuencia)).toList();

        Set<Integer> vistas = new HashSet<>();
        for (PointReading lectura : lecturas) {
            if (!vistas.add(lectura.secuencia())) {
                throw new IllegalArgumentException(
                        "La lectura numero " + lectura.secuencia() + " del punto " + idPunto + " esta dos veces");
            }
        }
    }

    /** Los valores en el orden de su número. */
    public List<BigDecimal> valores() {
        return lecturas.stream().map(PointReading::valor).toList();
    }
}

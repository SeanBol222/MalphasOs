package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Lo que un reporte dice de un parámetro de la plantilla de calibración: la resolución del equipo, los
 * patrones con que se calibró y lo que se leyó en cada punto.
 *
 * <p>El parámetro es el de la plantilla del tipo ({@code idParametro}) y se anota <b>su unidad de entonces</b>:
 * si la plantilla cambia la unidad de un parámetro, las lecturas de un borrador abierto están en la unidad
 * vieja y el reporte lo sabe, en vez de leerlas en la nueva.
 *
 * @param resolucion {@code d} del equipo, en la unidad del parámetro; nula mientras no se diga. Se guarda
 *     porque es un dato del equipo que el ingeniero lee de su placa o de su pantalla: la plantilla es del
 *     tipo y no lo sabe, y la del reporte anterior solo se sugiere
 * @param patrones los equipos patrón de este parámetro, con su copia
 * @param puntos lo medido, por punto de la plantilla
 */
public record ParameterRecord(
        UUID idParametro,
        UUID idUnidad,
        BigDecimal resolucion,
        List<CalibrationStandardCopy> patrones,
        List<PointRecord> puntos) {

    public ParameterRecord {
        if (idParametro == null || idUnidad == null) {
            throw new IllegalArgumentException("Un parametro de calibracion dice cual es y en que unidad esta");
        }
        if (resolucion != null) {
            if (resolucion.signum() <= 0) {
                throw new IllegalArgumentException("La resolucion del equipo es mayor que cero");
            }
            resolucion = AmbientConditions.normalizar(resolucion, "la resolucion");
            if (resolucion.signum() <= 0) {
                throw new IllegalArgumentException("La resolucion del equipo es mayor que cero");
            }
        }
        patrones = patrones == null ? List.of() : List.copyOf(patrones);
        puntos = puntos == null ? List.of() : List.copyOf(puntos);

        Set<UUID> patronesVistos = new HashSet<>();
        for (CalibrationStandardCopy patron : patrones) {
            if (!patronesVistos.add(patron.id())) {
                throw new IllegalArgumentException("El patron " + patron.nombre() + " esta dos veces en el parametro");
            }
        }
        Set<UUID> puntosVistos = new HashSet<>();
        for (PointRecord punto : puntos) {
            if (!puntosVistos.add(punto.idPunto())) {
                throw new IllegalArgumentException("El punto " + punto.idPunto() + " esta dos veces en el parametro");
            }
        }
        if (!puntos.isEmpty() && resolucion == null) {
            throw new IllegalArgumentException(
                    "Con lecturas hay que decir la resolucion del equipo: sin ella no hay incertidumbre");
        }
    }

    /** Sin patrones, resolución ni lecturas: el reporte no dice nada de este parámetro y no hace falta guardarlo. */
    public boolean vacio() {
        return resolucion == null && patrones.isEmpty() && puntos.isEmpty();
    }

    public Optional<CalibrationStandardCopy> patron(UUID idPatron) {
        return patrones.stream().filter(patron -> patron.id().equals(idPatron)).findFirst();
    }

    public Optional<PointRecord> punto(UUID idPunto) {
        return puntos.stream().filter(punto -> punto.idPunto().equals(idPunto)).findFirst();
    }

    /** Con otros patrones; un punto que citaba uno que ya no está queda sin patrón. */
    public ParameterRecord conPatrones(List<CalibrationStandardCopy> nuevos) {
        Set<UUID> ids = new HashSet<>();
        nuevos.forEach(patron -> ids.add(patron.id()));
        List<PointRecord> puntosAjustados = new ArrayList<>();
        for (PointRecord punto : puntos) {
            puntosAjustados.add(punto.idPatron() != null && !ids.contains(punto.idPatron())
                    ? new PointRecord(punto.idPunto(), null, punto.lecturas())
                    : punto);
        }

        return new ParameterRecord(idParametro, idUnidad, resolucion, nuevos, puntosAjustados);
    }

    public ParameterRecord conLecturas(BigDecimal nuevaResolucion, List<PointRecord> nuevosPuntos) {
        return new ParameterRecord(idParametro, idUnidad, nuevaResolucion, patrones, nuevosPuntos);
    }

    /** Si dice lo mismo que otro: los números por su valor, y de los patrones no cuenta el día de la copia. */
    public boolean diceLoMismoQue(ParameterRecord otro) {
        if (!idParametro.equals(otro.idParametro) || !idUnidad.equals(otro.idUnidad)
                || (resolucion == null) != (otro.resolucion == null)
                || (resolucion != null && resolucion.compareTo(otro.resolucion) != 0)
                || patrones.size() != otro.patrones.size() || puntos.size() != otro.puntos.size()) {
            return false;
        }

        boolean mismosPatrones = patrones.stream().allMatch(patron -> otro.patron(patron.id())
                .map(otroPatron -> patron.diceLoMismoQue(otroPatron) && patron.desdeOrden() == otroPatron.desdeOrden())
                .orElse(false));

        return mismosPatrones && puntos.stream().allMatch(punto -> otro.punto(punto.idPunto())
                .map(p -> Objects.equals(p.idPatron(), punto.idPatron()) && p.lecturas().equals(punto.lecturas()))
                .orElse(false));
    }
}

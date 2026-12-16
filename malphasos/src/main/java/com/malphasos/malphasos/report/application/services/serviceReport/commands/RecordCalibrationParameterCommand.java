package com.malphasos.malphasos.report.application.services.serviceReport.commands;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Registrar la resolución del equipo y las lecturas de un parámetro de la plantilla de calibración.
 *
 * <p>Llega la tabla completa del parámetro y sustituye la anterior, como una verificación: se corrige entera.
 * La unidad no viaja: es la del parámetro en la plantilla.
 *
 * <p>La resolución siempre; los puntos, opcionales: sin ellos se vacía la tabla (decidido el 2026-12-11).
 *
 * @param resolucion obligatoria —la exige el dominio—, también cuando no llegan puntos
 * @param puntos la tabla; vacía si no llega, y entonces se borran las lecturas del parámetro, también las del
 *     patrón, y quedan la resolución y los patrones
 */
public record RecordCalibrationParameterCommand(
        UUID id, UUID idParametro, BigDecimal resolucion, List<Point> puntos) {

    public RecordCalibrationParameterCommand {
        puntos = puntos == null ? List.of() : List.copyOf(puntos);
    }

    /**
     * Lo que se midió en un punto de la plantilla.
     *
     * @param lecturaPatron lo que marcó el patrón, solo en un punto libre de exactitud (V71); nula si no se envía
     * @param lecturas las del equipo; puede faltar si viene lo del patrón, y entonces es una lista vacía
     * @param lecturasPatron lo que marcó el patrón en cada toma, solo en un punto libre de repetibilidad (2026-12-15);
     *     vacía si no se envía
     */
    public record Point(UUID idPunto, BigDecimal lecturaPatron, List<Reading> lecturas, List<Reading> lecturasPatron) {

        public Point {
            lecturas = lecturas == null ? List.of() : List.copyOf(lecturas);
            lecturasPatron = lecturasPatron == null ? List.of() : List.copyOf(lecturasPatron);
        }

        /** Sin lecturas del patrón por toma. */
        public Point(UUID idPunto, BigDecimal lecturaPatron, List<Reading> lecturas) {
            this(idPunto, lecturaPatron, lecturas, List.of());
        }
    }

    public record Reading(int secuencia, BigDecimal valor) {
    }
}

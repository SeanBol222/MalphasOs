package com.malphasos.malphasos.report.application.services.serviceReport.commands;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Registrar la resolución del equipo y las lecturas de un parámetro de la plantilla de calibración.
 *
 * <p>Llega la tabla completa del parámetro y sustituye la anterior, como una verificación: se corrige entera.
 * La unidad no viaja: es la del parámetro en la plantilla.
 */
public record RecordCalibrationParameterCommand(
        UUID id, UUID idParametro, BigDecimal resolucion, List<Point> puntos) {

    /**
     * Las lecturas de un punto de la plantilla.
     *
     * @param idPatron con qué patrón del parámetro se tomaron; nulo si no se dice
     */
    public record Point(UUID idPunto, UUID idPatron, List<Reading> lecturas) {
    }

    public record Reading(int secuencia, BigDecimal valor) {
    }
}

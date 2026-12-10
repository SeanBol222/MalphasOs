package com.malphasos.malphasos.report.application.services.serviceReport.commands;

import java.util.UUID;

/** Quitar un equipo patrón de un parámetro de calibración de un reporte. */
public record RemoveCalibrationStandardCommand(UUID id, UUID idParametro, UUID idEquipoPatron) {
}

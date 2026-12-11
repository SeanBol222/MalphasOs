package com.malphasos.malphasos.report.application.services.serviceReport.commands;

import java.util.UUID;

/** Poner un equipo patrón del catálogo en un parámetro de calibración de un reporte, copiando su ficha y su U. */
public record UseCalibrationStandardCommand(UUID id, UUID idParametro, UUID idEquipoPatron) {
}

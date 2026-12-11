package com.malphasos.malphasos.report.application.model;

import java.util.UUID;

/**
 * Un informe listo para convertirse en PDF (2026-12-11): el informe técnico de siempre, {@link ReportSheet}, o el
 * informe de calibración, {@link CalibrationSheet}, que lo reemplaza en un reporte de calibración. Sellada para que
 * quien convierte despache por el tipo y el compilador diga si aparece uno que no sabe pintar.
 */
public sealed interface PrintableReport permits ReportSheet, CalibrationSheet {

    /** Si es un borrador: sale marcado y su PDF no se guarda, porque cambia. */
    boolean borrador();

    /** El reporte del que sale; con él se guarda el PDF de uno cerrado. */
    UUID idReporte();
}

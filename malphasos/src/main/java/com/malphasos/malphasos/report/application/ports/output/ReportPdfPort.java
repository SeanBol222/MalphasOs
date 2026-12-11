package com.malphasos.malphasos.report.application.ports.output;

import com.malphasos.malphasos.report.application.model.PrintableReport;

/**
 * Convierte el informe de un reporte en PDF (2026-10-17, RF-17). Lo implementa la plantilla HTML del
 * servidor y Gotenberg, que es Chromium sin pantalla en un contenedor interno. Desde el 2026-12-11 el informe
 * es el técnico o el de calibración, y cada uno tiene su plantilla.
 */
public interface ReportPdfPort {

    /** @throws ReportPdfUnavailableException si el conversor no responde o falla */
    byte[] render(PrintableReport hoja);
}

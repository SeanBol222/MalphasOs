package com.malphasos.malphasos.report.infrastructure.output.pdf;

import com.malphasos.malphasos.report.application.model.PrintableReport;
import com.malphasos.malphasos.report.application.ports.output.ReportPdfPort;
import com.malphasos.malphasos.report.application.ports.output.ReportPdfUnavailableException;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PdfConverterUnavailableException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * El informe en PDF con Gotenberg (2026-10-17, RF-17): el HTML de {@link ReportHtmlRenderer}, convertido.
 * El cliente de Gotenberg es compartido desde el 2026-10-18, cuando la hoja de vida empezó a usarlo. Desde el
 * 2026-12-11 convierte también el informe de calibración, con su plantilla: ver {@link PrintableReportRenderer}.
 */
@Component
@RequiredArgsConstructor
public class GotenbergReportPdfAdapter implements ReportPdfPort {

    private final PrintableReportRenderer renderer;
    private final GotenbergPdfConverter conversor;

    @Override
    public byte[] render(PrintableReport hoja) {
        try {
            return conversor.convertWithClosingAtBottom(
                    bajada -> renderer.render(hoja, bajada), renderer.cierre(hoja));
        } catch (PdfConverterUnavailableException caido) {
            throw new ReportPdfUnavailableException(caido);
        }
    }
}

package com.malphasos.malphasos.report.infrastructure.output.pdf;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.PrintableReport;
import com.malphasos.malphasos.report.application.model.ReportSheet;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.ClosingAtBottom;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * El HTML de un informe con la plantilla de su clase (2026-12-11): el técnico con {@code informe.html}, el de
 * calibración con {@code informe-calibracion.html}. El único sitio que despacha por el tipo, para quien convierte
 * y para quien calcula la huella del guardado.
 */
@Component
@RequiredArgsConstructor
public class PrintableReportRenderer {

    private final ReportHtmlRenderer tecnico;
    private final CalibrationHtmlRenderer calibracion;

    /** Con el cierre bajado tantos píxeles. */
    public String render(PrintableReport hoja, double bajadaDelCierre) {
        return switch (hoja) {
            case ReportSheet informe -> tecnico.render(informe, bajadaDelCierre);
            case CalibrationSheet informe -> calibracion.render(informe, bajadaDelCierre);
        };
    }

    /** Dónde van las firmas del informe: ver {@link ClosingAtBottom}. */
    public ClosingAtBottom.Spec cierre(PrintableReport hoja) {
        return switch (hoja) {
            case ReportSheet informe -> ReportHtmlRenderer.CIERRE;
            case CalibrationSheet informe -> CalibrationHtmlRenderer.CIERRE;
        };
    }
}

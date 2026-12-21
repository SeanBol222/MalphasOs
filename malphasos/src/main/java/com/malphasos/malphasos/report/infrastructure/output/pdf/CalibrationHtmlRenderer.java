package com.malphasos.malphasos.report.infrastructure.output.pdf;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.ClosingAtBottom;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PdfFonts;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.QrSvg;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

/**
 * Pinta el informe de calibración de un reporte en HTML con la plantilla {@code templates/informe-calibracion.html}
 * (2026-12-11), como {@link ReportHtmlRenderer} el técnico: aparte de la conversión, para probar qué se imprime sin
 * Gotenberg. El QR lleva al mismo documento del reporte en el frontend.
 */
@Component
public class CalibrationHtmlRenderer {

    /** Lo que es igual en toda gráfica; el ancho, el alto, el eje y el borde derecho los dice cada una (lote B). */
    private static final Map<String, Integer> LIENZO = Map.of(
            "ANTES_DEL_EJE", CalibrationSheet.Grafica.ANTES_DEL_EJE);

    /**
     * Las firmas al pie de la hoja donde cae el cierre: la misma marca y la misma línea que el informe técnico,
     * porque las firmas, el pie de página y el alto de la hoja son los mismos.
     */
    public static final ClosingAtBottom.Spec CIERRE = ReportHtmlRenderer.CIERRE;

    private final ITemplateEngine plantillas;
    private final String frontend;
    private final PoweredByMark marca;

    public CalibrationHtmlRenderer(ITemplateEngine plantillas, @Value("${app.frontend-url}") String frontend,
            PoweredByMark marca) {
        this.plantillas = plantillas;
        this.marca = marca;
        this.frontend = frontend.endsWith("/") ? frontend.substring(0, frontend.length() - 1) : frontend;
    }

    public String render(CalibrationSheet hoja) {
        return render(hoja, 0);
    }

    /** Con el cierre bajado tantos píxeles: ver {@link ClosingAtBottom}. */
    public String render(CalibrationSheet hoja, double bajadaDelCierre) {
        Context contexto = new Context(Locale.forLanguageTag("es-CO"));
        contexto.setVariable("estiloDelCierre", ClosingAtBottom.estilo(bajadaDelCierre));
        contexto.setVariable("hoja", hoja);
        contexto.setVariable("marca", marca);
        contexto.setVariable("qr", QrSvg.of(frontend + "/reportes/" + hoja.idReporte() + "/documento"));
        contexto.setVariable("lienzo", LIENZO);
        contexto.setVariable("svg", new ReportHtmlRenderer.Svg());
        contexto.setVariable("fuenteLatina", PdfFonts.LATINA);
        contexto.setVariable("fuenteLatinaExtendida", PdfFonts.LATINA_EXTENDIDA);

        return plantillas.process("informe-calibracion", contexto);
    }
}

package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * Lo que la plantilla del informe de calibración pinta en los casos que la maqueta no dibujó (2026-12-11): la leyenda
 * de la daga, la ‡ en la incertidumbre, un informe sin patrones, uno fuera de servicio, dos correos como mucho, y los
 * datos del cliente con caracteres de HTML, que se escriben como texto y nunca como marcado.
 */
class CalibrationHtmlRendererEdgesTest {

    private static final CalibrationHtmlRenderer RENDERER =
            new CalibrationHtmlRenderer(motor(), "https://malphasos.example/", new PoweredByMark("9.8.7"));

    private static SpringTemplateEngine motor() {
        ClassLoaderTemplateResolver plantillas = new ClassLoaderTemplateResolver();
        plantillas.setPrefix("templates/");
        plantillas.setSuffix(".html");
        plantillas.setTemplateMode(TemplateMode.HTML);
        plantillas.setCharacterEncoding("UTF-8");
        SpringTemplateEngine motor = new SpringTemplateEngine();
        motor.setTemplateResolver(plantillas);

        return motor;
    }

    private static CalibrationSheet hoja(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());
    }

    private static String html(UnaCalibracion calibracion) {
        return RENDERER.render(hoja(calibracion));
    }

    private static Document pintar(UnaCalibracion calibracion) {
        return Jsoup.parse(html(calibracion));
    }

    /** La plantilla con el primer parámetro renombrado y el segundo punto de su exactitud con el EMP interpolado. */
    private static CalibrationSnapshot cambiada(CalibrationSnapshot plantilla, String nombre) {
        List<CalibrationSnapshot.Parameter> parametros = plantilla.parametros().stream().map(p -> {
            if (!p.id().equals(plantilla.parametros().get(0).id())) {
                return p;
            }
            List<CalibrationSnapshot.Test> pruebas = p.pruebas().stream().map(t -> t != p.pruebas().get(0) ? t
                    : new CalibrationSnapshot.Test(t.id(), t.forma(), t.repeticiones(), t.carga(), t.puntos().stream()
                            .map(punto -> punto.orden() != 2 ? punto : new CalibrationSnapshot.Point(punto.id(),
                                    punto.orden(), punto.valor(), punto.posicion(), punto.emp(), true))
                            .toList()))
                    .toList();
            return new CalibrationSnapshot.Parameter(p.id(), nombre, p.idUnidad(), p.unidad(), p.resolucionEnCero(),
                    pruebas);
        }).toList();

        return new CalibrationSnapshot(plantilla.metodo(), parametros, plantilla.reglaDecision(), plantilla.calculo());
    }

    @Test
    @DisplayName("un EMP interpolado lleva † en su celda y la leyenda en la nota de su prueba, y en las otras no")
    void daga() {
        UnaCalibracion base = UnaCalibracion.termohigrometro();
        Document hoja = pintar(base.conPlantilla(plantilla -> cambiada(plantilla, "Temperatura")));

        Element temperatura = hoja.select(".rs-hoja[data-parte=parametro]").get(0);
        assertThat(temperatura.select("table[data-partible]").get(0).select("tbody tr").get(1).select("td").get(5)
                .text()).isEqualTo("±3 †");
        assertThat(temperatura.select("p.cg-nota").eachText())
                .containsExactly("5 de 5 conformes, ninguno con *. † EMP interpolado.",
                        "3 de 3 conformes, ninguno con *.");
        assertThat(hoja.select(".rs-hoja[data-parte=parametro]").get(1).text()).doesNotContain("†");
    }

    @Test
    @DisplayName("la ‡ en el patrón de la incertidumbre con más de un patrón, y sin ella con uno solo")
    void dobleDaga() {
        Element balanza = pintar(UnaCalibracion.balanza()).selectFirst("[data-incertidumbre] tbody tr");
        assertThat(balanza.select("td").eachText())
                .containsExactly("Masa", "Pesa 5 kg ‡ SIGMA Clase M1 · CAP-1642-26", "0,012 kg", "2", "0,1 kg, dos veces");

        assertThat(pintar(UnaCalibracion.termohigrometro()).select("[data-incertidumbre]").text()).doesNotContain("‡");
    }

    @Test
    @DisplayName("sin ningún patrón: la trazabilidad lo dice en vez de pintar una tabla vacía")
    void sinPatrones() {
        UnaCalibracion base = UnaCalibracion.termohigrometro().borrador().conRegistro(registro -> new CalibrationRecord(
                registro.condiciones(), registro.parametros().stream()
                        .map(p -> new ParameterRecord(p.idParametro(), p.idUnidad(), p.resolucion(), List.of(),
                                p.puntos()))
                        .toList()));
        Document hoja = pintar(base);

        assertThat(hoja.select("[data-trazabilidad]")).isEmpty();
        assertThat(hoja.selectFirst("[data-sin-patrones]").text())
                .isEqualTo("No se registró contra qué patrones se midió.");
        assertThat(hoja.select("[data-grafica]")).isEmpty();
        assertThat(hoja.select(".cg-meta").eachText()).allSatisfy(meta -> assertThat(meta).endsWith("· Sin patrón"));
    }

    @Test
    @DisplayName("fuera de servicio y sin lecturas: sin gráficas, sin próxima calibración y rayas en las tablas")
    void fueraDeServicio() {
        UnaCalibracion base = UnaCalibracion.balanza().conRegistro(registro -> new CalibrationRecord(
                registro.condiciones(), registro.parametros().stream()
                        .map(p -> new ParameterRecord(p.idParametro(), p.idUnidad(), null, p.patrones(), List.of()))
                        .toList()));
        base.resultado = ServiceResult.FUERA_DE_SERVICIO;
        Document hoja = pintar(base);

        assertThat(hoja.select("[data-grafica]")).isEmpty();
        assertThat(hoja.selectFirst("[data-proxima]").text()).isEqualTo("—");
        assertThat(hoja.selectFirst("[data-conformes]").text()).isEqualTo("Sin lecturas");
        assertThat(hoja.select("[data-error]").eachText()).isNotEmpty().containsOnly("—");
        assertThat(hoja.select("p.cg-nota").eachText()).contains("Sin resultados.");
        assertThat(hoja.select("[data-leyenda-asterisco]")).isEmpty();
    }

    @Test
    @DisplayName("como mucho dos correos del cliente en la portada")
    void dosCorreos() {
        UnaCalibracion base = UnaCalibracion.termohigrometro();
        base.correos = List.of("uno@ejemplo.co", "dos@ejemplo.co", "tres@ejemplo.co");

        assertThat(pintar(base).selectFirst("[data-correo]").text()).isEqualTo("uno@ejemplo.co · dos@ejemplo.co");
    }

    @Test
    @DisplayName("los datos con caracteres de HTML se escriben como texto: ni una etiqueta del cliente llega al marcado")
    void escapado() {
        UnaCalibracion base = UnaCalibracion.termohigrometro()
                .conPlantilla(plantilla -> cambiada(plantilla, "Temp <i>&</i> \"x\""));
        base.razonSocial = "<script>alert('x')</script> & \"Cía\" 'Ltda'";
        base.observaciones = "<b>negrita</b> & <img src=x onerror=alert(1)>";
        base.correos = List.of("a&b@ejemplo.co", "<c>@ejemplo.co");
        String html = html(base);
        Document hoja = Jsoup.parse(html);

        assertThat(html).doesNotContain("<script>alert").doesNotContain("<b>negrita").doesNotContain("<img src=x")
                .doesNotContain("<i>&</i>").doesNotContain("<c>@");
        assertThat(hoja.select("script")).hasSize(1);
        assertThat(hoja.select("img[onerror]")).isEmpty();
        assertThat(hoja.selectFirst("[data-cliente]").text()).startsWith("<script>alert('x')</script> & \"Cía\" 'Ltda'");
        assertThat(hoja.selectFirst("[data-observaciones]").text())
                .isEqualTo("Observaciones. <b>negrita</b> & <img src=x onerror=alert(1)>");
        assertThat(hoja.selectFirst("[data-correo]").text()).isEqualTo("a&b@ejemplo.co · <c>@ejemplo.co");
        assertThat(hoja.selectFirst("[data-titulo-parametro]").text()).isEqualTo("1 · Temp <i>&</i> \"x\"");
        // El título de la continuación viaja en un atributo y el guion lo pone como texto.
        assertThat(hoja.selectFirst("[data-continuacion]").attr("data-continuacion"))
                .isEqualTo("Temp <i>&</i> \"x\" · Exactitud (continuación)");
        assertThat(hoja.select("[data-resumen] tbody tr").get(0).select("td").get(0).text())
                .isEqualTo("Temp <i>&</i> \"x\"");
    }

    @Test
    @DisplayName("la aclaración del informe de calibración de la empresa sale como texto, nunca como marcado (V73)")
    void aclaracionEscapada() {
        UnaCalibracion base = UnaCalibracion.termohigrometro();
        base.aclaracionCalibracion = "<script>alert('x')</script> & <b>negrita</b>";
        String html = html(base);
        Document hoja = Jsoup.parse(html);

        assertThat(html).doesNotContain("<script>alert").doesNotContain("<b>negrita");
        assertThat(hoja.select("script")).hasSize(1);
        assertThat(hoja.select("[data-aclaracion]")).singleElement().satisfies(aclaracion -> assertThat(
                aclaracion.text()).isEqualTo("Aclaración del proceso. <script>alert('x')</script> & <b>negrita</b>"));
    }

    @Test
    @DisplayName("sin la aclaración del informe de calibración no hay bloque de aclaración (V73)")
    void sinAclaracion() {
        assertThat(pintar(UnaCalibracion.termohigrometro()).select("[data-aclaracion]")).isEmpty();
    }
}

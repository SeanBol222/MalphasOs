package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.ClosingAtBottom;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergDelCompose;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.LetrasDelPdf;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * El informe de calibración en PDF contra un Gotenberg de verdad (2026-12-11): que se reparta en hojas como la maqueta
 * aprobada —el termohigrómetro en cuatro, la balanza en tres—, que una parte que cabe no se parta, que una prueba
 * demasiado larga se parta entre puntos con su cabecera, y que las firmas queden al pie y nunca solas. Lo que se
 * imprime lo fija {@link CalibrationHtmlRendererTest}. Gotenberg arranca con la orden de producción, leída del compose
 * —ver {@link GotenbergDelCompose}—.
 */
@Testcontainers
class GotenbergCalibrationPdfAdapterTest {

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

    private static GotenbergReportPdfAdapter adaptador;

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

    @BeforeAll
    static void conectar() {
        adaptador = new GotenbergReportPdfAdapter(
                new PrintableReportRenderer(new ReportHtmlRenderer(motor(), "http://localhost:5173",
                        new PoweredByMark("9.8.7")),
                        new CalibrationHtmlRenderer(motor(), "http://localhost:5173", new PoweredByMark("9.8.7"))),
                new GotenbergPdfConverter("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000)));
    }

    private static byte[] pdf(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();
        CalibrationSheet hoja = CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());

        return adaptador.render(hoja);
    }

    /** El texto de cada página, sin espacios: Chromium separa las letras de lo que lleva espaciado. */
    private static List<String> paginas(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            List<String> paginas = new ArrayList<>();
            for (int pagina = 1; pagina <= documento.getNumberOfPages(); pagina++) {
                PDFTextStripper texto = new PDFTextStripper();
                texto.setStartPage(pagina);
                texto.setEndPage(pagina);
                paginas.add(texto.getText(documento).replaceAll("\\s+", ""));
            }

            return paginas;
        } catch (java.io.IOException ilegible) {
            throw new java.io.UncheckedIOException(ilegible);
        }
    }

    /**
     * Las páginas, contadas desde 1, en las que está el texto, sin mirar mayúsculas: los títulos de sección se pintan
     * en mayúsculas.
     */
    private static List<Integer> donde(List<String> paginas, String texto) {
        String buscado = texto.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
        List<Integer> donde = new ArrayList<>();
        for (int i = 0; i < paginas.size(); i++) {
            if (paginas.get(i).toLowerCase(java.util.Locale.ROOT).contains(buscado)) {
                donde.add(i + 1);
            }
        }

        return donde;
    }

    /** Las firmas al pie de la última página, con el resumen del servicio en la misma: nunca solas. */
    private static void firmasAlPie(byte[] pdf, List<String> paginas) {
        ClosingAtBottom.Posicion cierre = ClosingAtBottom.posicion(pdf, CalibrationHtmlRenderer.CIERRE).orElseThrow();
        assertThat(cierre.pagina()).isEqualTo(paginas.size());
        assertThat(cierre.base()).isCloseTo(CalibrationHtmlRenderer.CIERRE.baseObjetivo(), within(2.0));
        assertThat(donde(paginas, "Resumen del servicio")).containsExactly(paginas.size());
        assertThat(donde(paginas, "Declaración de conformidad")).containsExactly(paginas.size());
    }

    @Test
    @DisplayName("el termohigrómetro de la maqueta: cuatro hojas, la portada, una por parámetro entera y el cierre")
    void termohigrometro() {
        byte[] pdf = pdf(UnaCalibracion.termohigrometro());
        List<String> paginas = paginas(pdf);

        assertThat(paginas).hasSize(4);
        assertThat(donde(paginas, "Versión digital")).containsExactly(1);
        assertThat(donde(paginas, "TRAZABILIDAD · PATRONES USADOS")).containsExactly(1);
        // Cada parámetro cabe en su hoja, así que no se parte: sus dos pruebas van juntas.
        assertThat(donde(paginas, "1 · Temperatura")).containsExactly(2);
        assertThat(donde(paginas, "2 · Humedad relativa")).containsExactly(3);
        assertThat(donde(paginas, "Lecturas del equipo, de la 1 a la 10")).containsExactly(2, 3);
        assertThat(donde(paginas, "(continuación)")).isEmpty();
        assertThat(donde(paginas, "Resumen y cierre")).containsExactly(4);
        for (int pagina = 1; pagina <= 4; pagina++) {
            assertThat(paginas.get(pagina - 1)).contains("Página" + pagina + "de4", "N.º8C42F1");
        }
        firmasAlPie(pdf, paginas);
        assertThat(String.join("", paginas)).doesNotContain("BORRADOR");
    }

    @Test
    @DisplayName("la balanza de la maqueta: tres hojas, con sus tres pruebas en la hoja de la masa")
    void balanza() {
        byte[] pdf = pdf(UnaCalibracion.balanza());
        List<String> paginas = paginas(pdf);

        assertThat(paginas).hasSize(3);
        assertThat(donde(paginas, "1 · Masa")).containsExactly(2);
        assertThat(donde(paginas, "una carga de 60,0 kg en 5 posiciones")).containsExactly(2);
        assertThat(donde(paginas, "Lecturas del equipo, de la 1 a la 10")).containsExactly(2);
        assertThat(donde(paginas, "Resumen y cierre")).containsExactly(3);
        firmasAlPie(pdf, paginas);
    }

    @Test
    @DisplayName("doce puntos de treinta lecturas no caben ni en una hoja vacía: se parten entre puntos, con la cabecera"
            + " repetida, y la nota y la gráfica van con el último trozo")
    void repetibilidadLarga() {
        byte[] pdf = pdf(UnaCalibracion.repetibilidad(12, 30));
        List<String> paginas = paginas(pdf);

        assertThat(paginas).hasSize(4);
        // La prueba empieza en la hoja del parámetro y sigue en la siguiente, con su título y su cabecera.
        assertThat(donde(paginas, "1 · Temperatura")).containsExactly(2);
        assertThat(donde(paginas, "Temperatura · Repetibilidad (continuación)")).containsExactly(3);
        assertThat(donde(paginas, "Lecturas del equipo, de la 1 a la 30")).containsExactly(2, 3);
        // La nota y la gráfica van con el último trozo, después de la tabla entera (decidido el 2026-12-11).
        assertThat(donde(paginas, "banda gris: ±EMP del punto")).containsExactly(3);
        assertThat(donde(paginas, "12 de 12 conformes")).containsExactly(3);
        assertThat(paginas.get(2).indexOf("12de12conformes")).isGreaterThan(paginas.get(2).indexOf("31,10+0,10"));

        // Cada punto, entero en una sola hoja —su media lo dice—, y en orden: los primeros arriba, el resto después.
        List<Integer> hojaDeCadaPunto = new ArrayList<>();
        for (int punto = 0; punto < 12; punto++) {
            List<Integer> suyas = donde(paginas, (20 + punto) + ",10+0,10");
            assertThat(suyas).as("el punto X%d", punto + 1).hasSize(1);
            hojaDeCadaPunto.add(suyas.get(0));
        }
        assertThat(hojaDeCadaPunto).isSorted().contains(2, 3).containsOnly(2, 3);

        assertThat(donde(paginas, "Resumen y cierre")).containsExactly(4);
        firmasAlPie(pdf, paginas);
    }

    @Test
    @DisplayName("un borrador lleva la marca de agua en todas sus hojas")
    void borrador() {
        List<String> paginas = paginas(pdf(UnaCalibracion.termohigrometro().borrador()));

        assertThat(paginas).isNotEmpty().allSatisfy(pagina -> assertThat(pagina).contains("BORRADOR"));
    }

    @Test
    @DisplayName("R6 · la marca «Powered by MalphasOS» sale una vez en cada hoja, junto al número y sin tocar la dirección")
    void laMarcaEnCadaHoja() {
        for (UnaCalibracion calibracion : List.of(UnaCalibracion.balanza(), UnaCalibracion.termohigrometro().borrador())) {
            byte[] pdf = pdf(calibracion);
            int hojas = LetrasDelPdf.paginas(pdf);
            assertThat(hojas).isGreaterThanOrEqualTo(3);

            for (int pagina = 1; pagina <= hojas; pagina++) {
                assertThat(LetrasDelPdf.veces(pdf, pagina, "Powered by MalphasOS 9.8.7")).as("la hoja %d", pagina)
                        .isEqualTo(1);
                LetrasDelPdf.Caja marca = LetrasDelPdf.caja(pdf, pagina, "Powered by MalphasOS 9.8.7").orElseThrow();
                LetrasDelPdf.Caja numero =
                        LetrasDelPdf.caja(pdf, pagina, "Página " + pagina + " de " + hojas).orElseThrow();
                LetrasDelPdf.Caja direccion = LetrasDelPdf.caja(pdf, pagina,
                        "Carrera 1 N.º 2-3, Ciudad de Ejemplo · 300 000 0000").orElseThrow();
                assertThat(direccion.hasta()).isLessThan(marca.desde());
                assertThat(marca.hasta()).isLessThan(numero.desde());
                // R14 · las tres en la misma línea de base: 1046,00 (medido el 2026-12-20, segunda vuelta). Sin
                // el cuerpo cero de la caja del centro, la marca subía 1,5 px; con la caja arriba, 6,5.
                assertThat(marca.base()).as("la hoja %d, la línea de base de la marca", pagina)
                        .isCloseTo(numero.base(), within(0.25));
                assertThat(direccion.base()).as("la hoja %d, la línea de base de la dirección", pagina)
                        .isCloseTo(numero.base(), within(0.25));
            }
        }
    }
}

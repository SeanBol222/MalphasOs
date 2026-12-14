package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.malphasos.malphasos.report.application.ports.output.ReportPdfUnavailableException;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.ClosingAtBottom;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergDelCompose;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PdfContenido;
import com.malphasos.malphasos.shared.domain.image.DocumentImage;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.ReportSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnInforme;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * El informe en PDF contra un Gotenberg de verdad (2026-10-17, RF-17): la misma imagen que corre en el
 * compose, y desde el 2026-12-11 con su misma orden, leída de él —ver {@link GotenbergDelCompose}—. Lo
 * que se imprime lo fija {@link ReportHtmlRendererTest}; aquí, que la conversión funcione y que una hoja
 * carta sea una hoja: una página sin lecturas y dos con ellas.
 */
@Testcontainers
class GotenbergReportPdfAdapterTest {

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

    private static GotenbergReportPdfAdapter adaptador;

    /** Las veces que se llamó a Gotenberg: cada una es una conversión entera. */
    private static final AtomicInteger conversiones = new AtomicInteger();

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

    static PrintableReportRenderer renderizador() {
        return new PrintableReportRenderer(new ReportHtmlRenderer(motor(), "http://localhost:5173"),
                new CalibrationHtmlRenderer(motor(), "http://localhost:5173"));
    }

    @BeforeAll
    static void conectar() {
        adaptador = new GotenbergReportPdfAdapter(renderizador(),
                new GotenbergPdfConverter("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000)) {
                    @Override
                    public byte[] convert(String html) {
                        conversiones.incrementAndGet();

                        return super.convert(html);
                    }
                });
    }

    /** Las páginas del PDF: cada una es un objeto {@code /Type /Page}, que no es {@code /Pages}. */
    private static int paginas(byte[] pdf) {
        Matcher pagina = Pattern.compile("/Type\\s*/Page(?!s)").matcher(new String(pdf, StandardCharsets.ISO_8859_1));
        int cuantas = 0;
        while (pagina.find()) {
            cuantas++;
        }

        return cuantas;
    }

    @Test
    @DisplayName("sin lecturas, un PDF de una hoja")
    void unaHoja() {
        byte[] pdf = adaptador.render(ReportSheetComposer.compose(new UnInforme().vista()));

        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        assertThat(paginas(pdf)).isEqualTo(1);
    }

    @Test
    @DisplayName("con la lista de lo que Chromium carga, el logo, la firma y la letra, que van dentro de la página como data:, salen en el PDF (2026-12-11)")
    void loQueLaPaginaLlevaDentro() {
        // Chromium solo carga la página que se le manda (ver GotenbergComposeTest). Lo que el informe necesita
        // va dentro de ella como data:, que Gotenberg 8.38.1 no filtra; si una versión que sí lo filtrara, o una
        // lista mal escrita, lo dejara fuera, el PDF saldría igual, sin ello y sin error.
        UnInforme informe = new UnInforme();
        informe.logo = new DocumentImage(PdfContenido.png(40, 20, java.awt.Color.RED), "image/png");
        informe.firmaIngeniero = new DocumentImage(PdfContenido.png(60, 12, java.awt.Color.BLUE), "image/png");

        byte[] pdf = adaptador.render(ReportSheetComposer.compose(informe.vista()));

        assertThat(PdfContenido.imagenes(pdf, 1)).contains("#FF0000", "#0000FF");
        assertThat(PdfContenido.fuentes(pdf)).contains(PdfContenido.ARCHIVO);
    }

    @Test
    @DisplayName("con lecturas, dos: la segunda es la verificación metrológica")
    void dosHojas() {
        byte[] pdf = adaptador.render(ReportSheetComposer.compose(new UnInforme().conLecturas().vista()));

        assertThat(paginas(pdf)).isEqualTo(2);
    }

    @Test
    @DisplayName("las firmas y el pie van al final de la hoja 1 cuando cabe en una carta")
    void firmasAlPie() {
        // La línea objetivo es esta: la que deja el CSS. Si la plantilla cambia, hay que medirla otra vez.
        byte[] pdf = adaptador.render(ReportSheetComposer.compose(new UnInforme().conLecturas().vista()));

        ClosingAtBottom.Posicion cierre = ClosingAtBottom.posicion(pdf, ReportHtmlRenderer.CIERRE).orElseThrow();
        assertThat(cierre.pagina()).isEqualTo(1);
        assertThat(cierre.base()).isCloseTo(ReportHtmlRenderer.CIERRE.baseObjetivo(), within(2.0));
    }

    @Test
    @DisplayName("si el protocolo no cabe, va entero a la página siguiente y las firmas al pie de la suya, no a media hoja (2026-11-21, 2026-12-09)")
    void firmasAlPieConProtocoloLargo() {
        UnInforme informe = new UnInforme().conLecturas();
        for (int i = 0; i < 45; i++) {
            informe.conPaso("Paso número " + i + " del protocolo, con un nombre más bien largo",
                    com.malphasos.malphasos.report.domain.serviceReport.StepState.HECHO,
                    i % 3 == 0 ? "Una nota del paso" : null);
        }

        byte[] pdf = adaptador.render(ReportSheetComposer.compose(informe.vista()));

        // El informe técnico no cabe en una hoja, así que se reparte sin pasar del 75 % y cada bloque va
        // entero (2026-12-09): el protocolo llena él solo la segunda página, el cierre baja a la tercera con
        // las firmas al pie, y la verificación va en la cuarta. Hasta ese día el protocolo se partía entre la
        // primera y la segunda y salían tres. Con los ocho pasos que tiene como mucho un protocolo real, esto
        // no pasa: es el caso extremo.
        ClosingAtBottom.Posicion cierre = ClosingAtBottom.posicion(pdf, ReportHtmlRenderer.CIERRE).orElseThrow();
        assertThat(paginas(pdf)).isEqualTo(4);
        assertThat(cierre.pagina()).isEqualTo(3);
        assertThat(paginaCon(pdf, "PROTOCOLO DE MANTENIMIENTO PREVENTIVO")).isEqualTo(2);
        assertThat(cierre.base()).isCloseTo(ReportHtmlRenderer.CIERRE.baseObjetivo(), within(2.0));

        // La primera lleva la banda grande, con su título y el QR; desde la segunda, la estrecha de la hoja
        // de vida, con el número y el equipo, también en la verificación (2026-12-06). Y todas se numeran de
        // verdad: antes la continuación salía sin cabecera y su pie decía «Página 1 de 1» (2026-12-03).
        assertThat(textoDe(pdf, 1)).contains("Informe técnico N.º 1DC6F5", "Versión digital", "Página 1 de 4");
        for (int pagina = 2; pagina <= 4; pagina++) {
            assertThat(textoDe(pdf, pagina))
                    .as("la página %d", pagina)
                    .doesNotContain("Informe técnico N.º 1DC6F5", "Versión digital")
                    .contains("N.º 1DC6F5", "Tensiómetro · Serie SN-0001", "Página " + pagina + " de 4");
        }
        // Y la marca de borrador, que va fija, sale en las cuatro, la continuación incluida. Va girada, y el
        // texto del PDF la da letra por letra.
        for (int pagina = 1; pagina <= 4; pagina++) {
            assertThat(textoDe(pdf, pagina).replaceAll("\\s+", "")).as("la página %d", pagina).contains("BORRADOR");
        }
    }

    private static UnInforme conPasos(int cuantos) {
        UnInforme informe = new UnInforme().conLecturas();
        for (int i = 0; i < cuantos; i++) {
            informe.conPaso("Paso número " + i + " del protocolo, con un nombre más bien largo",
                    com.malphasos.malphasos.report.domain.serviceReport.StepState.HECHO,
                    i % 3 == 0 ? "Una nota del paso" : null);
        }

        return informe;
    }

    @ParameterizedTest(name = "{0} pasos, con lecturas: {1}")
    @CsvSource({"0, true", "3, false", "18, true"})
    @DisplayName("bajar las firmas al pie cuesta dos conversiones: medir y bajar (2026-12-05)")
    void dosConversiones(int pasos, boolean lecturas) {
        // Con estos tres, bajar justo lo calculado pasaba las firmas de página por medio píxel, y el informe
        // se convertía cuatro o seis veces.
        UnInforme informe = lecturas ? conPasos(pasos) : new UnInforme();
        if (!lecturas) {
            for (int i = 0; i < pasos; i++) {
                informe.conPaso("Paso número " + i + " del protocolo, con un nombre más bien largo",
                        com.malphasos.malphasos.report.domain.serviceReport.StepState.HECHO,
                        i % 3 == 0 ? "Una nota del paso" : null);
            }
        }
        conversiones.set(0);

        byte[] pdf = adaptador.render(ReportSheetComposer.compose(informe.vista()));

        assertThat(conversiones).hasValue(2);
        assertThat(ClosingAtBottom.posicion(pdf, ReportHtmlRenderer.CIERRE).orElseThrow().base())
                .isCloseTo(ReportHtmlRenderer.CIERRE.baseObjetivo(), within(2.0));
    }

    /** La página donde está el texto, sin contar espacios, o -1. */
    private static int paginaCon(byte[] pdf, String texto) {
        for (int pagina = 1; pagina <= paginas(pdf); pagina++) {
            if (textoDe(pdf, pagina).replaceAll("\\s+", "").contains(texto.replaceAll("\\s+", ""))) {
                return pagina;
            }
        }

        return -1;
    }

    @Test
    @DisplayName("si las firmas no caben, pasan a la página siguiente con el resumen del servicio (2026-12-03)")
    void firmasConElRelato() {
        // Con 18 pasos, el resumen del servicio —«Lo que se encontró y se hizo» hasta el 2026-12-09— cabía en
        // la primera página y las firmas no: pasaban solas a la segunda. Ahora pasan juntos.
        byte[] pdf = adaptador.render(ReportSheetComposer.compose(conPasos(18).vista()));

        assertThat(paginaCon(pdf, "RESUMEN DEL SERVICIO")).isEqualTo(2);
        assertThat(paginaCon(pdf, "Profesional de servicio")).isEqualTo(2);
        assertThat(paginas(pdf)).isEqualTo(3);
        // Y desde el 2026-12-09 el protocolo pasa con ellos: el informe técnico no cabe en una hoja, la
        // primera se llena sin pasar del 75 %, y la segunda no se queda con el cierre solo.
        assertThat(paginaCon(pdf, "PROTOCOLO DE MANTENIMIENTO PREVENTIVO")).isEqualTo(2);
        assertThat(ClosingAtBottom.posicion(pdf, ReportHtmlRenderer.CIERRE).orElseThrow().base())
                .isCloseTo(ReportHtmlRenderer.CIERRE.baseObjetivo(), within(2.0));
    }

    @Test
    @DisplayName("si el informe técnico cabe entero en una hoja, no se parte aunque pase del 75 % (2026-12-09)")
    void cabeEnteroNoSeParte() {
        // Con ocho pasos, el máximo de un protocolo real, el informe técnico llena la hoja 1 más allá del 75 %
        // pero cabe: va entero en ella, con las firmas al pie, y la verificación en la segunda.
        byte[] pdf = adaptador.render(ReportSheetComposer.compose(conPasos(8).vista()));

        assertThat(paginas(pdf)).isEqualTo(2);
        assertThat(paginaCon(pdf, "PROTOCOLO DE MANTENIMIENTO PREVENTIVO")).isEqualTo(1);
        assertThat(paginaCon(pdf, "Profesional de servicio")).isEqualTo(1);
        assertThat(ClosingAtBottom.posicion(pdf, ReportHtmlRenderer.CIERRE).orElseThrow().base())
                .isCloseTo(ReportHtmlRenderer.CIERRE.baseObjetivo(), within(2.0));
    }

    @Test
    @DisplayName("bajar las firmas al pie no deja una página en blanco detrás (2026-12-03)")
    void sinPaginaEnBlanco() {
        // Con 24 pasos, bajarlas hasta rozar el pie empujaba el relleno de debajo a una hoja nueva.
        byte[] pdf = adaptador.render(ReportSheetComposer.compose(conPasos(24).vista()));

        assertThat(paginas(pdf)).isEqualTo(3);
        assertThat(paginaCon(pdf, "Profesional de servicio")).isEqualTo(2);
    }

    private static String textoDe(byte[] pdf, int pagina) {
        try (org.apache.pdfbox.pdmodel.PDDocument documento = org.apache.pdfbox.Loader.loadPDF(pdf)) {
            org.apache.pdfbox.text.PDFTextStripper texto = new org.apache.pdfbox.text.PDFTextStripper();
            texto.setStartPage(pagina);
            texto.setEndPage(pagina);

            return texto.getText(documento);
        } catch (java.io.IOException ilegible) {
            throw new java.io.UncheckedIOException(ilegible);
        }
    }

    @Test
    @DisplayName("si el conversor no responde, lo dice con su excepción y no con la del cliente HTTP")
    void sinConversor() {
        GotenbergReportPdfAdapter caido = new GotenbergReportPdfAdapter(
                renderizador(), new GotenbergPdfConverter("http://localhost:1"));

        assertThatThrownBy(() -> caido.render(ReportSheetComposer.compose(new UnInforme().vista())))
                .isInstanceOf(ReportPdfUnavailableException.class);
    }

    @Test
    @DisplayName("con muchas lecturas la verificación sigue en otra hoja: no se recorta ninguna")
    void muchasLecturas() {
        // La hoja tenía altura fija con overflow oculto: lo que no cabía desaparecía del PDF sin avisar.
        UnInforme informe = new UnInforme().conLecturas();
        for (int i = 3; i <= 60; i++) {
            informe.lecturas.add(com.malphasos.malphasos.report.domain.serviceReport.VerificationReading.rehydrate(
                    java.util.UUID.randomUUID(), UnInforme.VERIFICACION, UnInforme.PUNTO, i,
                    new java.math.BigDecimal("100"), new java.math.BigDecimal("100.1"), true));
        }

        byte[] pdf = adaptador.render(ReportSheetComposer.compose(informe.vista()));

        assertThat(paginas(pdf)).isGreaterThan(2);
    }
}

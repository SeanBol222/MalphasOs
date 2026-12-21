package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.application.services.lifeSheet.UnaHojaDeVida;
import com.malphasos.malphasos.equipment.infrastructure.output.pdf.GotenbergLifeSheetPdfAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.pdf.LifeSheetHtmlRenderer;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.ReportSheetComposer;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.WorkOrderScheduleComposer;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.WorkOrderSummaryComposer;
import com.malphasos.malphasos.report.application.sheet.UnInforme;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.report.application.sheet.UnaOrdenAtendida;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.StepState;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergDelCompose;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrderDocument;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDocument;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObjectKey;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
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
 * Los cinco documentos de verdad, convertidos por un Chromium de verdad, sin rastro del navegador en sus bytes (R12,
 * R13; segunda vuelta, 2026-12-20). Las pruebas del conversor lo miran sobre una página de prueba; aquí va cada
 * documento por su propio adaptador: los dos informes bajan las firmas al pie con varias conversiones, la hoja de vida
 * lleva su pie aparte, y el resumen y el cronograma son apaisados. En todos, el archivo se reescribe entero: un solo
 * {@code startxref} y un solo {@code %%EOF}, sin {@code HeadlessChrome}, {@code Skia}, {@code Mozilla/5.0},
 * {@code ExifTool}, {@code X11} ni {@code Linux}, ni en los bytes ni dentro de ningún flujo descomprimido; el
 * diccionario de propiedades no lleva más que Título, Autor, Creador, Productor y fechas; y dice Autor, Creador,
 * Productor y el Título de la página.
 */
@Testcontainers
class GotenbergDocumentPropertiesTest {

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

    private static final PoweredByMark MARCA = new PoweredByMark("9.8.7");

    private static GotenbergPdfConverter conversor;

    /** Cuántas veces convirtió el conversor: los informes con el cierre al pie lo hacen más de una vez. */
    private static final AtomicInteger CONVERSIONES = new AtomicInteger();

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
        conversor = new GotenbergPdfConverter("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000)) {
            @Override
            public byte[] convert(String html) {
                CONVERSIONES.incrementAndGet();
                return super.convert(html);
            }

            @Override
            public byte[] convert(String html, String pie, double margenInferior) {
                CONVERSIONES.incrementAndGet();
                return super.convert(html, pie, margenInferior);
            }
        };
    }

    private static int veces(byte[] pdf, String texto) {
        return new String(pdf, StandardCharsets.ISO_8859_1).split(Pattern.quote(texto), -1).length - 1;
    }

    private static PDDocumentInformation propiedades(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            return documento.getDocumentInformation();
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    /** Lo que exigen R12 y R13 a un documento ya convertido. */
    private static void sellado(byte[] pdf, String autor, String titulo) {
        for (String rastro : RASTROS) {
            assertThat(veces(pdf, rastro)).as(rastro).isZero();
        }
        assertThat(dentroDeLosFlujos(pdf)).as("dentro de los flujos, ya descomprimidos").isEmpty();
        assertThat(veces(pdf, "startxref")).as("startxref").isEqualTo(1);
        assertThat(veces(pdf, "%%EOF")).as("%%EOF").isEqualTo(1);
        PDDocumentInformation info = propiedades(pdf);
        assertThat(info.getAuthor()).isEqualTo(autor);
        assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
        assertThat(info.getProducer()).isEqualTo("MalphasOS (Chromium)");
        assertThat(info.getTitle()).isEqualTo(titulo);
        assertThat(info.getCreationDate()).isNotNull();
        assertThat(info.getCOSObject().keySet()).extracting(COSName::getName)
                .isSubsetOf("Title", "Author", "Creator", "Producer", "CreationDate", "ModDate");
    }

    /** Lo que delataría al navegador o al sistema del servidor. */
    private static final List<String> RASTROS =
            List.of("HeadlessChrome", "Skia", "Mozilla/5.0", "ExifTool", "X11", "Linux");

    /**
     * Los rastros que aparecen dentro de algún flujo del PDF una vez descomprimido: el contenido de las páginas, las
     * fuentes, un paquete XMP. Los bytes del archivo no los ven, porque los flujos van comprimidos.
     */
    private static List<String> dentroDeLosFlujos(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            List<String> hallados = new java.util.ArrayList<>();
            COSDocument cos = documento.getDocument();
            for (COSObjectKey llave : cos.getXrefTable().keySet()) {
                COSBase objeto = cos.getObjectFromPool(llave).getObject();
                if (objeto instanceof COSStream flujo) {
                    byte[] contenido;
                    try (java.io.InputStream entrada = flujo.createInputStream()) {
                        contenido = entrada.readAllBytes();
                    }
                    for (String rastro : RASTROS) {
                        if (veces(contenido, rastro) > 0) {
                            hallados.add(rastro + " en el objeto " + llave);
                        }
                    }
                }
            }
            return hallados;
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    private static GotenbergReportPdfAdapter informes() {
        return new GotenbergReportPdfAdapter(new PrintableReportRenderer(
                new ReportHtmlRenderer(motor(), "http://localhost:5173", MARCA),
                new CalibrationHtmlRenderer(motor(), "http://localhost:5173", MARCA)), conversor);
    }

    @Test
    @DisplayName("una página mínima con sus dos metas, la que usa el conversor en sus pruebas")
    void paginaMinima() {
        byte[] pdf = conversor.convert("<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\" />"
                + "<title>Prueba</title><meta name=\"author\" content=\"Empresa de Ejemplo\" />"
                + "<meta name=\"generator\" content=\"MalphasOS 9.8.7\" /></head><body><p>hola</p></body></html>");

        sellado(pdf, "Empresa de Ejemplo", "Prueba");
    }

    @Test
    @DisplayName("el informe técnico de varias hojas, con las firmas bajadas al pie en varias conversiones")
    void informeTecnico() {
        UnInforme informe = new UnInforme().conLecturas();
        for (int i = 0; i < 18; i++) {
            informe.conPaso("Paso número " + i + " del protocolo, con un nombre más bien largo", StepState.HECHO, null);
        }
        int antes = CONVERSIONES.get();
        byte[] pdf = informes().render(ReportSheetComposer.compose(informe.cerrado(ServiceResult.OPERATIVO).vista()));

        assertThat(CONVERSIONES.get() - antes).as("conversiones").isGreaterThan(1);
        sellado(pdf, "Servicios de Ejemplo S.A.S.", "Informe técnico N.º 1DC6F5");
    }

    @Test
    @DisplayName("el informe de calibración de una balanza, en tres hojas")
    void informeDeCalibracion() {
        UnaCalibracion.Ejemplo ejemplo = UnaCalibracion.balanza().ejemplo();
        byte[] pdf = informes().render(CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion()));

        assertThat(propiedades(pdf).getTitle()).startsWith("Informe de calibración N.º ");
        sellado(pdf, "Servicios de Ejemplo S.A.S.", propiedades(pdf).getTitle());
    }

    @Test
    @DisplayName("la hoja de vida con historial largo, que lleva su pie aparte")
    void hojaDeVida() {
        byte[] pdf = new GotenbergLifeSheetPdfAdapter(
                new LifeSheetHtmlRenderer(motor(), "http://localhost:5173", MARCA), conversor)
                .render(new UnaHojaDeVida().conPasos(9).conServicios(40).impresa());

        sellado(pdf, "Servicios Biomédicos de Ejemplo S.A.S.", "Hoja de vida HV-CDN-0001");
    }

    @Test
    @DisplayName("el resumen y el cronograma de la orden, apaisados")
    void resumenYCronograma() {
        WorkOrderDocument base = UnaOrdenAtendida.documento(LocalDate.of(2026, 10, 18));
        WorkOrderDocument semestral = new WorkOrderDocument(base.version(), base.numero(), base.tipoServicio(),
                base.garantia(), "SEMESTRAL", base.fechaMantenimiento(), base.fechaEjecucion(), base.cliente(),
                base.sede(), base.ingeniero(), base.equipos());

        byte[] resumen = new GotenbergWorkOrderSummaryPdfAdapter(
                new WorkOrderSummaryHtmlRenderer(motor(), "http://localhost:5173", MARCA), conversor)
                .render(WorkOrderSummaryComposer.compose(UnaOrdenAtendida.ORDEN, semestral, UnaOrdenAtendida.reportes(),
                        "Empresa de Prueba", null));
        byte[] cronograma = new GotenbergWorkOrderSchedulePdfAdapter(
                new WorkOrderScheduleHtmlRenderer(motor(), "http://localhost:5173", MARCA), conversor)
                .render(WorkOrderScheduleComposer.compose(UnaOrdenAtendida.ORDEN, semestral,
                        UnaOrdenAtendida.reportes(), "Empresa de Prueba", null));

        sellado(resumen, "Empresa de Prueba", "Resumen de la orden N.º 1DC6F5");
        sellado(cronograma, "Empresa de Prueba", "Cronograma de la orden N.º 1DC6F5");
    }
}

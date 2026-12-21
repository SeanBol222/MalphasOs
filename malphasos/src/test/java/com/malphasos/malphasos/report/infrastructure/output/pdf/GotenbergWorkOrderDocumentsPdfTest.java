package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.sheet.UnaOrdenAtendida;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.WorkOrderScheduleComposer;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.WorkOrderSummaryComposer;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergDelCompose;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.LetrasDelPdf;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrderDocument;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * El resumen y el cronograma de una orden convertidos por un Chromium de verdad (2026-12-20): hasta ese día ninguno
 * de los dos tenía prueba con Gotenberg. Lo que se cuida es la marca «Powered by MalphasOS» con la versión (R6): una
 * vez en cada página, también en la primera, cuyo {@code @page :first} solo cambia el margen; dentro del margen de
 * abajo, de 28 px, y pegada a la derecha con sus 48 px de relleno. Y las propiedades del PDF que la página declara
 * (R13): un documento real, con la marca y su fuente dentro, las lleva hasta el archivo.
 */
@Testcontainers
class GotenbergWorkOrderDocumentsPdfTest {

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

    private static final PoweredByMark MARCA = new PoweredByMark("9.8.7");

    /** La hoja carta apaisada, en píxeles CSS: 11 × 8,5 pulgadas. */
    private static final double ANCHO_DE_LA_HOJA = 11 * 96;
    private static final double ALTO_DE_LA_HOJA = 8.5 * 96;

    /** El margen de abajo de las dos plantillas, en las dos reglas {@code @page}: no cambió con la marca (A5). */
    private static final double MARGEN_DE_ABAJO = 28;

    /** El relleno derecho de la caja de la marca. */
    private static final double RELLENO_DERECHO = 48;

    /** Los equipos de la orden larga: con cuarenta, las dos salen en más de una página. */
    private static final int EQUIPOS = 40;

    private static GotenbergWorkOrderSummaryPdfAdapter resumen;
    private static GotenbergWorkOrderSchedulePdfAdapter cronograma;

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
        GotenbergPdfConverter conversor =
                new GotenbergPdfConverter("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000));
        resumen = new GotenbergWorkOrderSummaryPdfAdapter(
                new WorkOrderSummaryHtmlRenderer(motor(), "http://localhost:5173", MARCA), conversor);
        cronograma = new GotenbergWorkOrderSchedulePdfAdapter(
                new WorkOrderScheduleHtmlRenderer(motor(), "http://localhost:5173", MARCA), conversor);
    }

    /** Una orden semestral de tantos equipos, repartidos en cuatro áreas, cada uno con su reporte cerrado. */
    private record Orden(WorkOrderDocument documento, List<ServiceReport> reportes) {
    }

    private static Orden orden(int equipos) {
        WorkOrderDocument base = UnaOrdenAtendida.documento(LocalDate.of(2026, 10, 18));
        List<WorkOrderDocument.Equipo> lista = new ArrayList<>();
        List<ServiceReport> reportes = new ArrayList<>();
        for (int i = 1; i <= equipos; i++) {
            UUID id = UUID.randomUUID();
            String n = String.format("%04d", i);
            lista.add(new WorkOrderDocument.Equipo(id, "Área " + (i % 4 + 1), "Monitor de signos vitales",
                    "Marca de Ejemplo", "Modelo " + n, "SN-" + n, "HV-CLE-" + n, "R" + String.format("%05d", i)));
            reportes.add(UnaOrdenAtendida.cerrado(UUID.randomUUID().toString(), id, ServiceResult.OPERATIVO,
                    i % 2 == 0 ? "Ana Pérez" : null));
        }
        WorkOrderDocument documento = new WorkOrderDocument(base.version(), base.numero(), base.tipoServicio(),
                base.garantia(), "SEMESTRAL", base.fechaMantenimiento(), base.fechaEjecucion(), base.cliente(),
                base.sede(), base.ingeniero(), lista);

        return new Orden(documento, reportes);
    }

    private static byte[] pdfDelResumen(int equipos, String empresa) {
        Orden orden = orden(equipos);

        return resumen.render(WorkOrderSummaryComposer.compose(UnaOrdenAtendida.ORDEN, orden.documento(),
                orden.reportes(), empresa, null));
    }

    private static byte[] pdfDelCronograma(int equipos, String empresa) {
        Orden orden = orden(equipos);

        return cronograma.render(WorkOrderScheduleComposer.compose(UnaOrdenAtendida.ORDEN, orden.documento(),
                orden.reportes(), empresa, null));
    }

    /**
     * La marca sale una vez en cada página, en una línea, dentro del margen de abajo y pegada a su borde derecho:
     * si la caja saliera del {@code @page} general, la primera página —la del {@code :first}— no la tendría.
     */
    private static void laMarcaEnCadaPagina(byte[] pdf) {
        int paginas = LetrasDelPdf.paginas(pdf);
        assertThat(paginas).as("la orden larga ocupa más de una página").isGreaterThanOrEqualTo(2);

        for (int pagina = 1; pagina <= paginas; pagina++) {
            assertThat(LetrasDelPdf.veces(pdf, pagina, MARCA.texto())).as("la página %d", pagina).isEqualTo(1);
            LetrasDelPdf.Caja marca = LetrasDelPdf.caja(pdf, pagina, MARCA.texto()).orElseThrow();
            assertThat(marca.lineas()).as("la página %d, en una línea", pagina).isEqualTo(1);
            assertThat(marca.base()).as("la página %d, dentro del margen de abajo", pagina)
                    .isGreaterThan(ALTO_DE_LA_HOJA - MARGEN_DE_ABAJO).isLessThan(ALTO_DE_LA_HOJA);
            assertThat(marca.hasta()).as("la página %d, pegada a la derecha", pagina)
                    .isLessThanOrEqualTo(ANCHO_DE_LA_HOJA - RELLENO_DERECHO + 0.5)
                    .isGreaterThan(ANCHO_DE_LA_HOJA - RELLENO_DERECHO - 10);
            assertThat(marca.desde()).as("la página %d, entera en su imagen", pagina)
                    .isGreaterThanOrEqualTo(ANCHO_DE_LA_HOJA - RELLENO_DERECHO - MARCA.ancho() - 0.5);
        }
    }

    private static PDDocumentInformation propiedades(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            return documento.getDocumentInformation();
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    @Nested
    @DisplayName("El resumen de la orden")
    class ElResumen {

        @Test
        @DisplayName("R6 · de varias páginas: la marca una vez en cada una, también en la primera")
        void variasPaginas() {
            laMarcaEnCadaPagina(pdfDelResumen(EQUIPOS, "Empresa de Prueba"));
        }

        @Test
        @DisplayName("R6 · de una página y sin empresa configurada: la marca sigue")
        void unaPaginaSinEmpresa() {
            byte[] pdf = pdfDelResumen(3, null);

            assertThat(LetrasDelPdf.paginas(pdf)).isEqualTo(1);
            assertThat(LetrasDelPdf.veces(pdf, 1, MARCA.texto())).isEqualTo(1);
        }

        @Test
        @DisplayName("R13 · el PDF dice la empresa como Autor, MalphasOS como Creador y Productor, y conserva el Título")
        void propiedades() {
            PDDocumentInformation info = GotenbergWorkOrderDocumentsPdfTest.propiedades(
                    pdfDelResumen(3, "Compañía «Ñandú» & Hijos S.A.S."));

            assertThat(info.getAuthor()).isEqualTo("Compañía «Ñandú» & Hijos S.A.S.");
            assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
            assertThat(info.getProducer()).isEqualTo("MalphasOS (Chromium)");
            assertThat(info.getTitle()).isEqualTo("Resumen de la orden N.º 1DC6F5");
        }

        @Test
        @DisplayName("R11 · sin empresa configurada, el PDF sale sin Autor y con su Creador")
        void sinAutor() {
            PDDocumentInformation info = GotenbergWorkOrderDocumentsPdfTest.propiedades(pdfDelResumen(3, null));

            assertThat(info.getAuthor()).isNull();
            assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
        }
    }

    @Nested
    @DisplayName("El cronograma de la orden")
    class ElCronograma {

        @Test
        @DisplayName("R6 · de varias páginas: la marca una vez en cada una, también en la primera")
        void variasPaginas() {
            laMarcaEnCadaPagina(pdfDelCronograma(EQUIPOS, "Empresa de Prueba"));
        }

        @Test
        @DisplayName("R6 · de una página y sin empresa configurada: la marca sigue")
        void unaPaginaSinEmpresa() {
            byte[] pdf = pdfDelCronograma(3, null);

            assertThat(LetrasDelPdf.paginas(pdf)).isEqualTo(1);
            assertThat(LetrasDelPdf.veces(pdf, 1, MARCA.texto())).isEqualTo(1);
        }

        @Test
        @DisplayName("R13 · el PDF dice la empresa como Autor, MalphasOS como Creador y Productor, y conserva el Título")
        void propiedades() {
            PDDocumentInformation info = GotenbergWorkOrderDocumentsPdfTest.propiedades(
                    pdfDelCronograma(3, "Compañía «Ñandú» & Hijos S.A.S."));

            assertThat(info.getAuthor()).isEqualTo("Compañía «Ñandú» & Hijos S.A.S.");
            assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
            assertThat(info.getProducer()).isEqualTo("MalphasOS (Chromium)");
            assertThat(info.getTitle()).isEqualTo("Cronograma de la orden N.º 1DC6F5");
        }
    }
}

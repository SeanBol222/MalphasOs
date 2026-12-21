package com.malphasos.malphasos.equipment.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.application.ports.output.LifeSheetPdfUnavailableException;
import com.malphasos.malphasos.equipment.application.services.lifeSheet.UnaHojaDeVida;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.ClosingAtBottom;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergDelCompose;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.LetrasDelPdf;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PdfContenido;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.RayasDelPdf;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * La hoja de vida en PDF contra un Gotenberg de verdad (2026-10-18): la misma imagen que corre en el
 * compose, y desde el 2026-12-11 con su misma orden, leída de él —ver {@link GotenbergDelCompose}—. Lo
 * que se imprime lo fija {@link LifeSheetHtmlRendererTest}; aquí, que una hoja sea una página. Es lo que
 * falló al imprimir desde el navegador: la hoja 1 no cabía en una carta.
 */
@Testcontainers
class GotenbergLifeSheetPdfAdapterTest {

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

    private static GotenbergLifeSheetPdfAdapter adaptador;

    /** R15 · la línea de arriba del pie, en px desde arriba de la página: donde estaba en main (2026-12-20). */
    private static final double LINEA_DEL_PIE = 1011.0;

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
        adaptador = new GotenbergLifeSheetPdfAdapter(
                new LifeSheetHtmlRenderer(motor(), "http://localhost:5173", new PoweredByMark("9.8.7")),
                new GotenbergPdfConverter("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000)));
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
    @DisplayName("una hoja de vida con unos pocos servicios son dos páginas: la hoja 1 cabe en una carta")
    void dosPaginas() {
        byte[] pdf = adaptador.render(new UnaHojaDeVida().conPasos(3).conServicios(2).impresa());

        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        assertThat(paginas(pdf)).isEqualTo(2);
    }

    @Test
    @DisplayName("con la lista de lo que Chromium carga, el logo, la foto y la letra, que van dentro de la página como data:, salen en el PDF (2026-12-11)")
    void loQueLaPaginaLlevaDentro() {
        // Chromium solo carga la página que se le manda (ver GotenbergComposeTest). Lo que la hoja necesita va
        // dentro de ella como data:, que Gotenberg 8.38.1 no filtra; si una versión que sí lo filtrara, o una
        // lista mal escrita, lo dejara fuera, el PDF saldría igual, sin ello y sin error. La letra del pie, que
        // Chromium pinta aparte, también.
        String foto = "data:image/png;base64,"
                + java.util.Base64.getEncoder().encodeToString(PdfContenido.png(50, 30, java.awt.Color.GREEN));
        byte[] pdf = adaptador.render(new UnaHojaDeVida()
                .conLogo(com.malphasos.malphasos.company.domain.serviceCompany.CompanyLogo.of(
                        PdfContenido.png(40, 20, java.awt.Color.RED)))
                .conFoto(foto)
                .conPasos(3).conServicios(2).impresa());

        assertThat(PdfContenido.imagenes(pdf, 1)).contains("#FF0000", "#00FF00");
        // Toda en Archivo, también el pie: si una parte cayera en la letra de reserva, Liberation Sans, saldría
        // aquí con su nombre. El informe técnico no puede exigir tanto (ver PdfContenido.fuentes).
        assertThat(PdfContenido.fuentes(pdf)).isEqualTo(java.util.Set.of(PdfContenido.ARCHIVO));
        assertThat(textoDe(pdf, 1)).contains("Página 1 de 2");
    }

    @Test
    @DisplayName("con un protocolo largo y cuarenta servicios la hoja 2 sigue en más páginas, sin recortar nada")
    void historialLargo() {
        byte[] pdf = adaptador.render(new UnaHojaDeVida().conPasos(9).conServicios(40).impresa());

        assertThat(paginas(pdf)).isGreaterThan(3);
        // Cada página de la hoja 2, también las de continuación, abre con su cabecera (2026-12-03).
        for (int pagina = 2; pagina <= paginas(pdf); pagina++) {
            assertThat(textoDe(pdf, pagina)).as("la página %d", pagina).contains("N.º HV-CDN-0001");
        }
    }

    @Test
    @DisplayName("R6 · con un historial largo, la marca «Powered by MalphasOS» sale una vez en cada página, entre el código y el número")
    void laMarcaEnCadaPagina() {
        byte[] pdf = adaptador.render(new UnaHojaDeVida().conPasos(9).conServicios(40).impresa());
        int paginas = LetrasDelPdf.paginas(pdf);
        assertThat(paginas).isGreaterThan(3);

        for (int pagina = 1; pagina <= paginas; pagina++) {
            assertThat(LetrasDelPdf.veces(pdf, pagina, "Powered by MalphasOS 9.8.7")).as("la página %d", pagina)
                    .isEqualTo(1);
            LetrasDelPdf.Caja codigo = LetrasDelPdf.caja(pdf, pagina, "FT-HV-01 · Actualizada el").orElseThrow();
            LetrasDelPdf.Caja marca = LetrasDelPdf.caja(pdf, pagina, "Powered by MalphasOS 9.8.7").orElseThrow();
            LetrasDelPdf.Caja numero =
                    LetrasDelPdf.caja(pdf, pagina, "Página " + pagina + " de " + paginas).orElseThrow();
            assertThat(codigo.hasta()).isLessThan(marca.desde());
            assertThat(marca.hasta()).isLessThan(numero.desde());
            assertThat(marca.lineas()).isEqualTo(1);
            // R14 · las tres en la misma línea de base: 1032,00 (medido el 2026-12-20, segunda vuelta). Con la
            // marca de 16 px, «Powered by» quedaba 0,5 px por debajo de «Página».
            assertThat(marca.base()).as("la página %d, la línea de base de la marca", pagina)
                    .isCloseTo(numero.base(), org.assertj.core.api.Assertions.within(0.25));
            assertThat(codigo.base()).as("la página %d, la línea de base del código", pagina)
                    .isCloseTo(numero.base(), org.assertj.core.api.Assertions.within(0.25));
        }
    }

    @Test
    @DisplayName("R15 · la marca de 20 px no mueve la línea de arriba del pie: sigue a 1011 px en cada página")
    void laLineaDelPieNoSeMueve() {
        for (UnaHojaDeVida hoja : List.of(new UnaHojaDeVida(), new UnaHojaDeVida().conPasos(9).conServicios(40))) {
            byte[] pdf = adaptador.render(hoja.impresa());
            int paginas = LetrasDelPdf.paginas(pdf);

            for (int pagina = 1; pagina <= paginas; pagina++) {
                // La raya de 48 a 768 px más baja de la página es el borde de arriba del pie: las del cuerpo
                // quedan por encima del margen, que empieza en 1008. Medida en main con la marca de 16 px:
                // 1011,0. Sin el margen de -2 px de la imagen, la fila crece y la línea sube a 1007.
                double linea = RayasDelPdf.de(pdf, pagina, 700).stream()
                        .filter(raya -> raya.desde() < 49 && raya.hasta() > 767)
                        .mapToDouble(RayasDelPdf.Raya::arriba).max().orElseThrow();
                assertThat(linea).as("la página %d de %d, la línea de arriba del pie", pagina, paginas)
                        .isCloseTo(LINEA_DEL_PIE, org.assertj.core.api.Assertions.within(0.25));
            }
        }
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

    @ParameterizedTest(name = "con {0} servicios")
    @ValueSource(ints = {0, 2, 8, 12, 20, 25, 30, 35, 40})
    @DisplayName("el servicio técnico va al pie de la última página, quepa con el historial o vaya solo (2026-11-21)")
    void cierreAlPie(int servicios) {
        // Con 40 el cierre no cabe tras el historial y va solo a la quinta: antes quedaba arriba de ella.
        // La línea objetivo es la del pie de una hoja que cabe en una página. Con varias puede quedar algo
        // más abajo sin que nadie lo baje —es donde corta Chromium—, pero nunca sobre el pie numerado.
        byte[] pdf = adaptador.render(new UnaHojaDeVida().conPasos(9).conServicios(servicios).impresa());

        ClosingAtBottom.Posicion cierre = ClosingAtBottom.posicion(pdf, LifeSheetHtmlRenderer.CIERRE).orElseThrow();
        assertThat(cierre.pagina()).isEqualTo(paginas(pdf));
        assertThat(cierre.base()).isBetween(
                LifeSheetHtmlRenderer.CIERRE.baseObjetivo() - 2, LifeSheetHtmlRenderer.CIERRE.limite());
    }

    @ParameterizedTest(name = "con {0} pasos y {1} servicios")
    @CsvSource({"3, 22", "9, 5", "9, 20", "3, 7", "9, 10", "3, 24"})
    @DisplayName("con el cierre al final del historial o solo en su última página, llega al pie en dos conversiones (2026-12-05)")
    void cierreSoloEnDosConversiones(int pasos, int servicios) {
        // Desde el 2026-12-06 el historial lleva un renglón en blanco y no seis, y el cierre ya no se va solo a
        // otra página cuando cabe tras el último servicio: barridos ese día los mismos 62 tamaños, el cierre
        // queda siempre en la página del historial, 58 en dos conversiones y 4 en una —les queda menos de un
        // renglón y el cierre se queda donde está, algo más bajo y sobre el pie numerado—. El último caso pasó
        // de 25 servicios a 24 por eso. Lo de abajo es de antes de ese día:
        // en los cuatro primeros el cierre no cupo tras el historial y la página de antes acaba con un hueco:
        // de 97, 41, 25 y 47 píxeles con las firmas. Sin ellas (2026-12-06) el cierre es más bajo y con 9 pasos y
        // 4 servicios ya cabe al pie a la primera: el primer caso pasó a 3 pasos y 22 servicios, con un hueco de
        // 25. Barridos ese día 62 tamaños, de 0 a 30 servicios con 3 y con 9 pasos: 61 en una o dos conversiones
        // y uno, 9 pasos y 6 servicios con un hueco de 29, en cuatro, también al pie. Las primeras filas caían en él sin mover el cierre, y costaba tres
        // conversiones. En los dos últimos el historial llega a la página del cierre: bajarlo es lineal, y
        // contar el hueco de la página de antes lo estropearía.
        java.util.concurrent.atomic.AtomicInteger conversiones = new java.util.concurrent.atomic.AtomicInteger();
        GotenbergLifeSheetPdfAdapter contado = new GotenbergLifeSheetPdfAdapter(
                new LifeSheetHtmlRenderer(motor(), "http://localhost:5173", new PoweredByMark("9.8.7")),
                new GotenbergPdfConverter("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000)) {
                    @Override
                    public byte[] convert(String html, String pie, double margenInferior) {
                        conversiones.incrementAndGet();

                        return super.convert(html, pie, margenInferior);
                    }
                });

        byte[] pdf = contado.render(new UnaHojaDeVida().conPasos(pasos).conServicios(servicios).impresa());

        ClosingAtBottom.Posicion cierre = ClosingAtBottom.posicion(pdf, LifeSheetHtmlRenderer.CIERRE).orElseThrow();
        assertThat(conversiones).hasValue(2);
        assertThat(cierre.pagina()).isEqualTo(paginas(pdf));
        assertThat(cierre.base()).isCloseTo(LifeSheetHtmlRenderer.CIERRE.baseObjetivo(), org.assertj.core.api.Assertions.within(2.0));
    }

    @Test
    @DisplayName("si el conversor no responde, lo dice con la excepción de la hoja de vida")
    void sinConversor() {
        GotenbergLifeSheetPdfAdapter caido = new GotenbergLifeSheetPdfAdapter(
                new LifeSheetHtmlRenderer(motor(), "http://localhost:5173", new PoweredByMark("9.8.7")),
                new GotenbergPdfConverter("http://localhost:1"));

        assertThatThrownBy(() -> caido.render(new UnaHojaDeVida().impresa()))
                .isInstanceOf(LifeSheetPdfUnavailableException.class);
    }

    @Test
    @DisplayName("manda el pie aparte, con su margen: es lo que numera las páginas")
    void mandaElPie() {
        // Sin el pie, el PDF saldría igual de bien y sin número de página: el conteo de páginas no lo ve.
        GotenbergPdfConverter conversor = Mockito.mock(GotenbergPdfConverter.class);
        LifeSheetHtmlRenderer renderer = new LifeSheetHtmlRenderer(motor(), "http://localhost:5173",
                new PoweredByMark("9.8.7"));
        new GotenbergLifeSheetPdfAdapter(renderer, conversor).render(new UnaHojaDeVida().impresa());

        ArgumentCaptor<String> pie = ArgumentCaptor.forClass(String.class);
        Mockito.verify(conversor).convertWithClosingAtBottom(
                Mockito.any(),
                pie.capture(),
                Mockito.eq(LifeSheetHtmlRenderer.MARGEN_DEL_PIE),
                Mockito.eq(LifeSheetHtmlRenderer.CIERRE),
                Mockito.any());
        assertThat(pie.getValue()).contains("pageNumber", "totalPages", "FT-HV-01");
    }
}

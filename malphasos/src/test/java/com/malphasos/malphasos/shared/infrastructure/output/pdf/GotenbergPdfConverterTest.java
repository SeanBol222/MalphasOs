package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Cuántas conversiones pide a la vez el conversor (2026-12-11): como mucho {@code app.pdf.parallel-conversions},
 * vengan de donde vengan. En lugar de Gotenberg, un servidor HTTP local que tarda en contestar y cuenta cuántas
 * peticiones tiene abiertas a la vez.
 */
class GotenbergPdfConverterTest {

    private static final byte[] PDF = {'%', 'P', 'D', 'F'};

    private HttpServer servidor;
    private final AtomicInteger abiertas = new AtomicInteger();
    private final AtomicInteger maximo = new AtomicInteger();
    private final AtomicInteger atendidas = new AtomicInteger();
    /** Se abre con la primera petición que llega al servidor. */
    private final CountDownLatch primeraAbierta = new CountDownLatch(1);
    private volatile long tarda = 150;
    /** Lo que contesta el servidor: unos bytes que empiezan como un PDF y no lo son, salvo que una prueba lo cambie. */
    private volatile byte[] respuesta = PDF;
    /** El cuerpo de cada petición que llegó, en UTF-8: las partes del formulario que se mandaron. */
    private final List<String> cuerpos = new CopyOnWriteArrayList<>();

    @BeforeEach
    void levantar() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.setExecutor(Executors.newCachedThreadPool());
        servidor.createContext("/forms/chromium/convert/html", intercambio -> {
            int ahora = abiertas.incrementAndGet();
            maximo.accumulateAndGet(ahora, Math::max);
            primeraAbierta.countDown();
            try (InputStream cuerpo = intercambio.getRequestBody()) {
                cuerpos.add(new String(cuerpo.readAllBytes(), StandardCharsets.UTF_8));
                Thread.sleep(tarda);
            } catch (InterruptedException interrumpido) {
                Thread.currentThread().interrupt();
            } finally {
                abiertas.decrementAndGet();
            }
            atendidas.incrementAndGet();
            byte[] contesta = respuesta;
            intercambio.sendResponseHeaders(200, contesta.length);
            try (OutputStream salida = intercambio.getResponseBody()) {
                salida.write(contesta);
            }
        });
        servidor.start();
    }

    @AfterEach
    void bajar() {
        servidor.stop(0);
    }

    private String url() {
        return "http://127.0.0.1:" + servidor.getAddress().getPort();
    }

    /** Tantas conversiones a la vez, cada una en su hilo, soltadas juntas. */
    private List<byte[]> convertirALaVez(GotenbergPdfConverter conversor, int cuantas) throws Exception {
        ExecutorService hilos = Executors.newFixedThreadPool(cuantas);
        CountDownLatch salida = new CountDownLatch(1);
        try {
            List<Future<byte[]>> enCurso = new ArrayList<>();
            for (int i = 0; i < cuantas; i++) {
                enCurso.add(hilos.submit(() -> {
                    salida.await();
                    return conversor.convert("<p>hola</p>");
                }));
            }
            salida.countDown();
            List<byte[]> pdfs = new ArrayList<>();
            for (Future<byte[]> conversion : enCurso) {
                pdfs.add(conversion.get(30, TimeUnit.SECONDS));
            }

            return pdfs;
        } finally {
            hilos.shutdownNow();
        }
    }

    @Test
    @DisplayName("ocho conversiones a la vez con dos turnos: Gotenberg nunca tiene más de dos abiertas, y las ocho salen")
    void dosALaVez() throws Exception {
        List<byte[]> pdfs = convertirALaVez(new GotenbergPdfConverter(url(), 2, Duration.ofSeconds(30)), 8);

        assertThat(pdfs).hasSize(8).allSatisfy(pdf -> assertThat(pdf).isEqualTo(PDF));
        assertThat(atendidas).hasValue(8);
        assertThat(maximo.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("con un turno, el de un servidor de dos vCPU, las conversiones van de una en una")
    void deUnaEnUna() throws Exception {
        convertirALaVez(new GotenbergPdfConverter(url(), 1, Duration.ofSeconds(30)), 6);

        assertThat(atendidas).hasValue(6);
        assertThat(maximo.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("una conversión que no consigue turno a tiempo no se queda esperando: el conversor no está disponible")
    void sinTurnoATiempo() throws Exception {
        tarda = 2000;
        GotenbergPdfConverter conversor = new GotenbergPdfConverter(url(), 1, Duration.ofMillis(200));
        ExecutorService otro = Executors.newSingleThreadExecutor();
        try {
            Future<byte[]> ocupada = otro.submit(() -> conversor.convert("<p>larga</p>"));
            // Con un límite: si la primera nunca llega a Gotenberg, la prueba falla en vez de quedarse colgada.
            assertThat(primeraAbierta.await(10, TimeUnit.SECONDS)).as("la primera conversión llegó a Gotenberg").isTrue();

            assertThatThrownBy(() -> conversor.convert("<p>otra</p>"))
                    .isInstanceOf(PdfConverterUnavailableException.class);
            assertThat(ocupada.get(30, TimeUnit.SECONDS)).isEqualTo(PDF);
            // La que no tuvo turno nunca llegó a Gotenberg.
            assertThat(atendidas).hasValue(1);
        } finally {
            otro.shutdownNow();
        }
    }

    @Test
    @DisplayName("cero conversiones a la vez es una configuracion imposible: no arranca, en vez de esperar siempre")
    void ceroTurnos() {
        assertThatThrownBy(() -> new GotenbergPdfConverter(url(), 0, Duration.ofMillis(200)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("una conversión que falla devuelve su turno: la siguiente no espera")
    void elFalloDevuelveElTurno() {
        GotenbergPdfConverter caido = new GotenbergPdfConverter("http://127.0.0.1:1", 1, Duration.ofMillis(200));

        assertThatThrownBy(() -> caido.convert("<p>uno</p>")).isInstanceOf(PdfConverterUnavailableException.class)
                .cause().isNotInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> caido.convert("<p>dos</p>")).isInstanceOf(PdfConverterUnavailableException.class)
                .cause().isNotInstanceOf(IllegalStateException.class);
    }

    /** Una página que declara sus propiedades como las plantillas (2026-12-20); su cuerpo usa Archivo de reserva. */
    static String conMetas(String autor) {
        return "<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\" />"
                + "<title>Informe técnico N.º 1DC6F5</title>"
                + (autor == null ? "" : "<meta name=\"author\" content=\"" + autor + "\" />")
                + "<meta name=\"generator\" content=\"MalphasOS 9.8.7\" /></head><body><p>hola</p></body></html>";
    }

    /** El valor del campo de formulario con ese nombre, tal como llegó; {@code null} si no llegó. */
    private static String campo(String cuerpo, String nombre) {
        int cabecera = cuerpo.indexOf("name=\"" + nombre + "\"");
        if (cabecera < 0) {
            return null;
        }
        int desde = cuerpo.indexOf("\r\n\r\n", cabecera) + 4;

        return cuerpo.substring(desde, cuerpo.indexOf("\r\n--", desde));
    }

    private static PDDocumentInformation propiedades(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            return documento.getDocumentInformation();
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    /**
     * R13 · los bytes no dicen nada del navegador, de Skia ni de ExifTool, y el archivo tiene un solo final: una
     * actualización añadida al final dejaría dentro el diccionario de Chromium.
     */
    static void sinRastroDelNavegador(byte[] pdf) {
        for (String rastro : List.of("HeadlessChrome", "Skia", "Mozilla/5.0", "ExifTool")) {
            assertThat(PdfMetadataTest.veces(pdf, rastro)).as(rastro).isZero();
        }
        assertThat(PdfMetadataTest.veces(pdf, "startxref")).isEqualTo(1);
    }

    @Test
    @DisplayName("R13 · una página con sus metas sale sellada por el servidor, sin mandarle a Gotenberg el campo metadata")
    void sellaElServidor() {
        respuesta = PdfMetadataTest.comoElDeChromium();
        byte[] pdf = new GotenbergPdfConverter(url(), 1, Duration.ofSeconds(30))
                .convert(conMetas("Compañía «Ñandú» &amp; Hijos"));

        assertThat(cuerpos).hasSize(1);
        assertThat(cuerpos.get(0)).doesNotContain("name=\"metadata\"");
        PDDocumentInformation info = propiedades(pdf);
        assertThat(info.getAuthor()).isEqualTo("Compañía «Ñandú» & Hijos");
        assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
        assertThat(info.getProducer()).isEqualTo("MalphasOS (Chromium)");
        sinRastroDelNavegador(pdf);
    }

    @Test
    @DisplayName("R13 · una página sin metas se manda y se devuelve como antes, byte a byte")
    void sinMetasComoAntes() {
        byte[] pdf = new GotenbergPdfConverter(url(), 1, Duration.ofSeconds(30)).convert("<p>hola</p>");

        assertThat(pdf).isEqualTo(PDF);
        assertThat(cuerpos).hasSize(1);
        assertThat(cuerpos.get(0)).doesNotContain("name=\"metadata\"");
        assertThat(campo(cuerpos.get(0), "printBackground")).isEqualTo("true");
    }

    @Test
    @DisplayName("R13 · con pie, las propiedades salen de la página: las del pie no cuentan")
    void conPieLasDeLaPagina() {
        respuesta = PdfMetadataTest.comoElDeChromium();
        String pie = "<html><head><meta name=\"generator\" content=\"OTRO\" />"
                + "<meta name=\"author\" content=\"PIE\" /></head><body>pie</body></html>";
        byte[] pdf = new GotenbergPdfConverter(url(), 1, Duration.ofSeconds(30)).convert(conMetas(null), pie, 0.5);

        assertThat(cuerpos.get(0)).doesNotContain("name=\"metadata\"");
        assertThat(campo(cuerpos.get(0), "marginBottom")).isEqualTo("0.50");
        PDDocumentInformation info = propiedades(pdf);
        assertThat(info.getAuthor()).isNull();
        assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
        sinRastroDelNavegador(pdf);
    }

    @Test
    @DisplayName("C3 · si lo que devuelve Gotenberg no se puede abrir, la conversión falla, y devuelve su turno")
    void sinSellarNoSeEntrega() {
        GotenbergPdfConverter conversor = new GotenbergPdfConverter(url(), 1, Duration.ofMillis(500));

        assertThatThrownBy(() -> conversor.convert(conMetas("Empresa")))
                .isInstanceOf(PdfConverterUnavailableException.class).hasCauseInstanceOf(IOException.class);
        assertThatThrownBy(() -> conversor.convert(conMetas("Empresa"), "<p>pie</p>", 0.5))
                .isInstanceOf(PdfConverterUnavailableException.class).hasCauseInstanceOf(IOException.class);
        // El turno se devolvió: la siguiente no espera a darse por no atendida.
        assertThat(conversor.convert("<p>hola</p>")).isEqualTo(PDF);
        assertThat(atendidas).hasValue(3);
    }

    /** Un PDF de tantas páginas con una línea de texto cada una: reescribirlo con PDFBox tarda lo suyo. */
    private static byte[] deTantasPaginas(int paginas) {
        try (PDDocument documento = new PDDocument()) {
            org.apache.pdfbox.pdmodel.font.PDType1Font letra = new org.apache.pdfbox.pdmodel.font.PDType1Font(
                    org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA);
            for (int i = 0; i < paginas; i++) {
                org.apache.pdfbox.pdmodel.PDPage hoja = new org.apache.pdfbox.pdmodel.PDPage();
                documento.addPage(hoja);
                try (org.apache.pdfbox.pdmodel.PDPageContentStream contenido =
                        new org.apache.pdfbox.pdmodel.PDPageContentStream(documento, hoja)) {
                    contenido.beginText();
                    contenido.setFont(letra, 12);
                    contenido.newLineAtOffset(72, 700);
                    contenido.showText("Hoja " + i);
                    contenido.endText();
                }
            }
            java.io.ByteArrayOutputStream salida = new java.io.ByteArrayOutputStream();
            documento.save(salida, org.apache.pdfbox.pdfwriter.compress.CompressParameters.NO_COMPRESSION);
            return salida.toByteArray();
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    @Test
    @DisplayName("C1 · sella fuera del turno: mientras una reescribe su PDF, otra ya convierte con el único turno")
    void sellaFueraDelTurno() throws Exception {
        tarda = 0;
        respuesta = deTantasPaginas(3000);
        GotenbergPdfConverter conversor = new GotenbergPdfConverter(url(), 1, Duration.ofSeconds(30));
        ExecutorService hilo = Executors.newSingleThreadExecutor();
        try {
            // La primera trae metas: tras la llamada, reescribe un PDF de tres mil páginas.
            Future<Long> primera = hilo.submit(() -> {
                conversor.convert(conMetas("Empresa de Ejemplo"));
                return System.nanoTime();
            });
            while (atendidas.get() < 1) {
                Thread.sleep(1);
            }
            // La segunda, sin metas, no reescribe nada: solo necesita el turno, que la primera devolvió al recibir
            // su PDF. Si el sello fuera dentro del turno, esperaría a que la primera terminara de reescribir.
            conversor.convert("<p>hola</p>");
            long segundaTermina = System.nanoTime();
            long primeraTermina = primera.get(60, TimeUnit.SECONDS);

            assertThat(atendidas).hasValue(2);
            assertThat(segundaTermina).as("la segunda acaba antes que la primera, que aún sellaba")
                    .isLessThan(primeraTermina);
        } finally {
            hilo.shutdownNow();
        }
    }

    @Nested
    @Testcontainers
    @DisplayName("R13 · con Gotenberg de verdad, el PDF dice sus propiedades (2026-12-20)")
    class ConGotenberg {

        @Container
        private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

        private static GotenbergPdfConverter conversor() {
            return new GotenbergPdfConverter("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000));
        }

        @Test
        @DisplayName("con autor: Autor, Creador y Productor, y el Título de la página")
        void conAutor() {
            byte[] pdf = conversor().convert(conMetas("Compañía «Ñandú» &amp; Hijos &quot;S.A.S.&quot;"));
            PDDocumentInformation info = propiedades(pdf);

            assertThat(info.getAuthor()).isEqualTo("Compañía «Ñandú» & Hijos \"S.A.S.\"");
            assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
            assertThat(info.getProducer()).isEqualTo("MalphasOS (Chromium)");
            assertThat(info.getTitle()).isEqualTo("Informe técnico N.º 1DC6F5");
            assertThat(info.getCreationDate()).isNotNull();
            sinRastroDelNavegador(pdf);
        }

        @Test
        @DisplayName("sin autor, el PDF no dice «Autor», ni siquiera vacío")
        void sinAutor() {
            byte[] pdf = conversor().convert(conMetas(null));
            PDDocumentInformation info = propiedades(pdf);

            assertThat(info.getCOSObject().containsKey(org.apache.pdfbox.cos.COSName.AUTHOR)).isFalse();
            assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
            assertThat(info.getProducer()).isEqualTo("MalphasOS (Chromium)");
            sinRastroDelNavegador(pdf);
        }

        @Test
        @DisplayName("una página sin metas se convierte como antes: el Creador sigue siendo el de Chromium")
        void sinMetas() {
            PDDocumentInformation info = propiedades(conversor().convert(
                    "<!doctype html><html><head><title>Sin metas</title></head><body><p>hola</p></body></html>"));

            assertThat(info.getCreator()).contains("HeadlessChrome");
            assertThat(info.getProducer()).startsWith("Skia/PDF");
            assertThat(info.getAuthor()).isNull();
            assertThat(info.getTitle()).isEqualTo("Sin metas");
        }

        @Test
        @DisplayName("la conversión con pie también las escribe, y el pie no las cambia")
        void conPie() {
            String pie = "<html><head><meta name=\"generator\" content=\"OTRO\" /></head><body>"
                    + "<span class=\"pageNumber\"></span></body></html>";
            byte[] pdf = conversor().convert(conMetas("Empresa de Ejemplo"), pie, 0.5);
            PDDocumentInformation info = propiedades(pdf);

            assertThat(info.getAuthor()).isEqualTo("Empresa de Ejemplo");
            assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
            assertThat(info.getProducer()).isEqualTo("MalphasOS (Chromium)");
            assertThat(info.getTitle()).isEqualTo("Informe técnico N.º 1DC6F5");
            sinRastroDelNavegador(pdf);
        }

        @Test
        @DisplayName("con el cierre al pie, que convierte varias veces y mide cada PDF ya sellado, también")
        void conElCierreAlPie() {
            java.util.concurrent.atomic.AtomicInteger vueltas = new java.util.concurrent.atomic.AtomicInteger();
            byte[] pdf = conversor().convertWithClosingAtBottom(bajada -> {
                vueltas.incrementAndGet();
                return "<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\" /><title>Con cierre</title>"
                        + "<meta name=\"author\" content=\"Empresa de Ejemplo\" />"
                        + "<meta name=\"generator\" content=\"MalphasOS 9.8.7\" />"
                        + "<style>@page{size:letter;margin:0}body{margin:0;font:12px sans-serif}</style></head>"
                        + "<body><p>Lo de arriba</p><div style=\"height:" + bajada + "px\"></div><p>FIRMAS</p>"
                        + "</body></html>";
            }, new ClosingAtBottom.Spec("FIRMAS", 700, 792));

            assertThat(vueltas).as("más de una conversión").hasValueGreaterThan(1);
            assertThat(ClosingAtBottom.posicion(pdf, new ClosingAtBottom.Spec("FIRMAS", 700, 792)).orElseThrow()
                    .base()).isCloseTo(700, org.assertj.core.api.Assertions.within(ClosingAtBottom.YA_ESTA));
            PDDocumentInformation info = propiedades(pdf);
            assertThat(info.getAuthor()).isEqualTo("Empresa de Ejemplo");
            assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
            assertThat(info.getTitle()).isEqualTo("Con cierre");
            sinRastroDelNavegador(pdf);
        }
    }
}

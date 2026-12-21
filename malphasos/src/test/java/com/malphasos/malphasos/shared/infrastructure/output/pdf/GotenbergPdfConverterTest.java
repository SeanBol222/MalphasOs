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
            intercambio.sendResponseHeaders(200, PDF.length);
            try (OutputStream respuesta = intercambio.getResponseBody()) {
                respuesta.write(PDF);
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

    @Test
    @DisplayName("R13 · una página con sus metas manda el campo metadata, con el JSON de PdfMetadata, en UTF-8")
    void mandaLosMetadatos() {
        new GotenbergPdfConverter(url(), 1, Duration.ofSeconds(30)).convert(conMetas("Compañía «Ñandú» &amp; Hijos"));

        assertThat(cuerpos).hasSize(1);
        assertThat(campo(cuerpos.get(0), "metadata")).isEqualTo("{\"Author\":\"Compañía «Ñandú» & Hijos\","
                + "\"Creator\":\"MalphasOS 9.8.7\",\"Producer\":\"MalphasOS (Chromium)\"}");
    }

    @Test
    @DisplayName("R13 · una página sin metas se manda como antes, sin el campo metadata")
    void sinMetasSinCampo() {
        new GotenbergPdfConverter(url(), 1, Duration.ofSeconds(30)).convert("<p>hola</p>");

        assertThat(cuerpos).hasSize(1);
        assertThat(cuerpos.get(0)).doesNotContain("name=\"metadata\"");
        assertThat(campo(cuerpos.get(0), "printBackground")).isEqualTo("true");
    }

    @Test
    @DisplayName("R13 · con pie, el campo va una vez y sale de la página: el pie no lleva metadatos")
    void conPieUnaVez() {
        String pie = "<html><head><meta name=\"generator\" content=\"OTRO\" />"
                + "<meta name=\"author\" content=\"PIE\" /></head><body>pie</body></html>";
        new GotenbergPdfConverter(url(), 1, Duration.ofSeconds(30)).convert(conMetas(null), pie, 0.5);

        String cuerpo = cuerpos.get(0);
        assertThat(cuerpo.split("name=\"metadata\"", -1)).hasSize(2);
        assertThat(campo(cuerpo, "metadata"))
                .isEqualTo("{\"Creator\":\"MalphasOS 9.8.7\",\"Producer\":\"MalphasOS (Chromium)\"}");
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

        private static PDDocumentInformation propiedades(byte[] pdf) {
            try (PDDocument documento = Loader.loadPDF(pdf)) {
                return documento.getDocumentInformation();
            } catch (IOException ilegible) {
                throw new UncheckedIOException(ilegible);
            }
        }

        @Test
        @DisplayName("con autor: Autor, Creador y Productor, y el Título de la página")
        void conAutor() {
            PDDocumentInformation info =
                    propiedades(conversor().convert(conMetas("Compañía «Ñandú» &amp; Hijos &quot;S.A.S.&quot;")));

            assertThat(info.getAuthor()).isEqualTo("Compañía «Ñandú» & Hijos \"S.A.S.\"");
            assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
            assertThat(info.getProducer()).isEqualTo("MalphasOS (Chromium)");
            assertThat(info.getTitle()).isEqualTo("Informe técnico N.º 1DC6F5");
        }

        @Test
        @DisplayName("sin autor, el PDF no dice «Autor», ni siquiera vacío")
        void sinAutor() {
            PDDocumentInformation info = propiedades(conversor().convert(conMetas(null)));

            assertThat(info.getAuthor()).isNull();
            assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
            assertThat(info.getProducer()).isEqualTo("MalphasOS (Chromium)");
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
            PDDocumentInformation info = propiedades(conversor().convert(conMetas("Empresa de Ejemplo"), pie, 0.5));

            assertThat(info.getAuthor()).isEqualTo("Empresa de Ejemplo");
            assertThat(info.getCreator()).isEqualTo("MalphasOS 9.8.7");
            assertThat(info.getProducer()).isEqualTo("MalphasOS (Chromium)");
            assertThat(info.getTitle()).isEqualTo("Informe técnico N.º 1DC6F5");
        }
    }
}

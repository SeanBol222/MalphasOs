package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Lo que la página que se convierte puede alcanzar desde el Chromium de Gotenberg (2026-12-11, revisión de
 * seguridad): nada fuera de ella misma. Chromium ejecuta el JavaScript de las plantillas —el informe técnico
 * pagina con él— y, sin lista de lo permitido, una página podía pedir a la red interna lo que quisiera: el
 * backend, Keycloak, el propio Gotenberg en {@code localhost:3000}. Hoy ninguna plantilla mete texto del
 * usuario sin escapar, así que no había por dónde; esto cierra la puerta por si alguna lo hiciera.
 *
 * <p>El conversor arranca con la orden de producción, leída del compose ({@link GotenbergDelCompose}), y al
 * lado hay un vecino en la misma red —otro Gotenberg, que responde y anota en su registro cada ruta que no
 * conoce—, que hace de cualquier servicio interno.
 *
 * <p>Cada canal se comprueba por su cuenta —un marco por conversión, y los demás con aserciones blandas—:
 * si la lista se abre, el fallo dice todos los canales por los que salió la página, no solo el primero.
 */
@Testcontainers
class GotenbergNetworkIsolationTest {

    private static final Network RED = Network.newNetwork();

    @Container
    private static final GenericContainer<?> VECINO =
            new GenericContainer<>(GotenbergDelCompose.servicio(GotenbergDelCompose.PRODUCCION).imagen())
                    .withNetwork(RED)
                    .withNetworkAliases("vecino")
                    .withExposedPorts(3000)
                    .waitingFor(Wait.forHttp("/health").forStatusCode(200));

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor().withNetwork(RED);

    private static GotenbergPdfConverter conversor;

    @BeforeAll
    static void conectar() {
        conversor = new GotenbergPdfConverter("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000));
    }

    private static String texto(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(documento);
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"http://localhost:3000/health", "http://vecino:3000/health"})
    @DisplayName("lo que un marco de la página carga de la red interna no llega al PDF: ni del propio Gotenberg ni de un vecino")
    void noLee(String direccion) {
        // Un marco no necesita CORS: lo que carga se pinta tal cual. Sin la lista, el PDF traía el estado de
        // salud del propio Gotenberg y del vecino, con sus componentes. Un marco por conversión, porque los dos
        // pintan lo mismo y en el mismo PDF no se sabría cuál salió.
        byte[] pdf = conversor.convert("""
                <!doctype html><html><head><meta charset="utf-8"></head><body>
                <p>LA PAGINA PROPIA</p>
                <iframe src="%s" width="600" height="120"></iframe>
                </body></html>
                """.formatted(direccion));
        String texto = texto(pdf);

        assertThat(texto).contains("LA PAGINA PROPIA");
        assertThat(texto).doesNotContain("status", "chromium", "libreoffice");
    }

    @Test
    @DisplayName("una página no llega ni a mandar la petición a otro contenedor, por script ni por imagen")
    void noEnvia() throws Exception {
        // Una petición que no se puede leer —sin CORS— igual llega y hace lo que haga: por eso se mira el
        // registro del vecino y no el PDF. La XHR es síncrona para que esté hecha antes de imprimir.
        String marca = UUID.randomUUID().toString();
        byte[] pdf = conversor.convert("""
                <!doctype html><html><head><meta charset="utf-8"></head><body>
                <p>LA PAGINA PROPIA</p>
                <script>
                  try {
                    var peticion = new XMLHttpRequest();
                    peticion.open('POST', 'http://vecino:3000/xhr-%1$s', false);
                    peticion.send('x');
                  } catch (rechazada) {}
                </script>
                <img src="http://vecino:3000/img-%1$s" width="10" height="10">
                </body></html>
                """.formatted(marca));
        assertThat(texto(pdf)).contains("LA PAGINA PROPIA");

        String registro = registroDelVecino(marca);
        assertSoftly(canales -> {
            canales.assertThat(registro).as("por XMLHttpRequest").doesNotContain("/xhr-" + marca);
            canales.assertThat(registro).as("por imagen").doesNotContain("/img-" + marca);
        });
    }

    @Test
    @DisplayName("ni por WebSocket ni por fetch, que no esperan a que la página cargue")
    void niPorWebSocketNiPorFetch() throws Exception {
        // Estas dos van por detrás: la página carga sin esperarlas y el conversor de la aplicación podría imprimir
        // antes de que salieran. Aquí se le pide a Gotenberg que espere a que las dos acaben, para que su
        // ausencia en el registro diga algo. El WebSocket no es HTTP corriente, y por eso va aparte.
        String marca = UUID.randomUUID().toString();
        String pagina = """
                <!doctype html><html><head><meta charset="utf-8"></head><body>
                <p>LA PAGINA PROPIA</p>
                <script>
                  var pendientes = 2;
                  function una() { if (--pendientes === 0) { window.listo = true; } }
                  try {
                    var socket = new WebSocket('ws://vecino:3000/ws-%1$s');
                    socket.onclose = una;
                  } catch (rechazado) { una(); }
                  fetch('http://vecino:3000/fetch-%1$s', { mode: 'no-cors' }).then(una, una);
                </script>
                </body></html>
                """.formatted(marca);
        MultiValueMap<String, Object> partes = new LinkedMultiValueMap<>();
        partes.add("files", new ByteArrayResource(pagina.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return "index.html";
            }
        });
        partes.add("waitForExpression", "window.listo === true");

        byte[] pdf = RestClient.create("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000))
                .post()
                .uri("/forms/chromium/convert/html")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(partes)
                .retrieve()
                .body(byte[].class);
        assertThat(texto(pdf)).contains("LA PAGINA PROPIA");

        String registro = registroDelVecino(marca);
        assertSoftly(canales -> {
            canales.assertThat(registro).as("por WebSocket").doesNotContain("/ws-" + marca);
            canales.assertThat(registro).as("por fetch").doesNotContain("/fetch-" + marca);
        });
    }

    /**
     * El registro del vecino cuando ya anotó todo lo que la página le hubiera mandado: se le manda una petición
     * de control desde fuera, después de convertir, y se espera a verla. Sin ella, mirar el registro demasiado
     * pronto pasaría siempre.
     */
    private static String registroDelVecino(String marca) throws IOException, InterruptedException {
        HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(
                        "http://" + VECINO.getHost() + ":" + VECINO.getMappedPort(3000) + "/control-" + marca)).build(),
                HttpResponse.BodyHandlers.discarding());
        Instant limite = Instant.now().plus(Duration.ofSeconds(20));
        while (!VECINO.getLogs().contains("/control-" + marca) && Instant.now().isBefore(limite)) {
            Thread.sleep(100);
        }
        String registro = VECINO.getLogs();
        assertThat(registro).contains("/control-" + marca);

        return registro;
    }
}

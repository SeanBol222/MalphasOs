package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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

    @BeforeEach
    void levantar() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.setExecutor(Executors.newCachedThreadPool());
        servidor.createContext("/forms/chromium/convert/html", intercambio -> {
            int ahora = abiertas.incrementAndGet();
            maximo.accumulateAndGet(ahora, Math::max);
            primeraAbierta.countDown();
            try (InputStream cuerpo = intercambio.getRequestBody()) {
                cuerpo.readAllBytes();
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
}

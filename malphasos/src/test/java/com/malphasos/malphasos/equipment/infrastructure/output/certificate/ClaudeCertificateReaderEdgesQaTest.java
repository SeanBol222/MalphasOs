package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.application.ports.output.CertificateReaderException;
import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingFailure;
import com.malphasos.malphasos.equipment.domain.referenceStandard.UnitOption;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cómo el lector con IA decide si lo que respondió el servicio es una lectura (QA, segunda ronda completa,
 * 2026-12-20): la forma de cada campo, el motivo de fin y los bloques de texto. Contra un servidor falso local y con
 * una clave inventada: ninguna prueba sale a la API real.
 */
class ClaudeCertificateReaderEdgesQaTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final List<UnitOption> UNIDADES =
            List.of(UnitOption.of(UUID.randomUUID(), "°C", "Temperatura", null, null));

    private static final String PUNTO = """
            {"unidad": "°C", "unidadComoAparece": "°C", "punto": "40 °C", "incertidumbre": "0.30",
             "factorCobertura": "2", "esRelativa": false, "pagina": 2, "confianza": "ALTA"}""";

    private static String extraccion(String puntos) {
        return """
                {"esCertificadoDeCalibracion": true,
                 "serie": {"valor": "TH-0000", "pagina": 1, "confianza": "ALTA"},
                 "certificado": {"valor": "LE-1", "pagina": 1, "confianza": "ALTA"},
                 "laboratorio": {"valor": null, "pagina": null, "confianza": "ALTA"},
                 "fechaCalibracion": {"valor": null, "pagina": null, "confianza": "ALTA"},
                 "rango": {"valor": null, "pagina": null, "confianza": "ALTA"},
                 "resolucion": {"valor": null, "pagina": null, "confianza": "ALTA"},
                 "puntos": %s}""".formatted(puntos);
    }

    private static CertificateExtraction leer(String texto) {
        return ClaudeCertificateReaderAdapter.extraccion(JSON.readTree(texto), 1, 2);
    }

    @Test
    @DisplayName("la forma buena se lee")
    void laBuena() {
        assertThat(leer(extraccion("[" + PUNTO + "]")).puntos()).hasSize(1);
    }

    @Test
    @DisplayName("puntos que no son una lista no se leen, aunque dentro haya algo con forma de punto")
    void puntosQueNoSonLista() {
        assertThatThrownBy(() -> leer(extraccion("{\"a\": " + PUNTO + "}")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "un punto sin «{0}» no se lee")
    @ValueSource(strings = {"incertidumbre", "factorCobertura", "unidad", "pagina", "esRelativa"})
    @DisplayName("lo que falta no se completa con nulo")
    void loQueFalta(String campo) {
        String sinCampo = PUNTO.replaceFirst("\"" + campo + "\": [^,}]+,?", "");

        assertThat(sinCampo).doesNotContain("\"" + campo + "\"");
        assertThatThrownBy(() -> leer(extraccion("[" + sinCampo + "]"))).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "«{0}» nulo no se admite")
    @ValueSource(strings = {"unidad", "unidadComoAparece", "punto", "confianza"})
    @DisplayName("un nulo solo se admite donde el esquema lo admite")
    void nuloDondeNoSeAdmite(String campo) {
        String conNulo = PUNTO.replaceFirst("\"" + campo + "\": \"[^\"]*\"", "\"" + campo + "\": null");

        assertThat(conNulo).contains("\"" + campo + "\": null");
        assertThatThrownBy(() -> leer(extraccion("[" + conNulo + "]"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("una página con decimales no es un entero")
    void paginaConDecimales() {
        assertThatThrownBy(() -> leer(extraccion("[" + PUNTO.replace("\"pagina\": 2", "\"pagina\": 2.5") + "]")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("un booleano escrito como texto no es un booleano")
    void booleanoComoTexto() {
        assertThatThrownBy(() -> leer(extraccion("[" + PUNTO.replace("\"esRelativa\": false",
                "\"esRelativa\": \"false\"") + "]"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> leer(extraccion("[" + PUNTO + "]").replace("\"esCertificadoDeCalibracion\": true",
                "\"esCertificadoDeCalibracion\": \"true\"")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private HttpServer servidor;
    private volatile String respuesta = "{}";

    @BeforeEach
    void unServidorFalso() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        servidor.createContext("/", intercambio -> {
            intercambio.getRequestBody().readAllBytes();
            byte[] bytes = respuesta.getBytes(StandardCharsets.UTF_8);
            intercambio.getResponseHeaders().add("content-type", "text/event-stream");
            intercambio.sendResponseHeaders(200, bytes.length);
            intercambio.getResponseBody().write(bytes);
            intercambio.close();
        });
        servidor.start();
    }

    @AfterEach
    void apagar() {
        servidor.stop(0);
    }

    private ClaudeCertificateReaderAdapter lector() {
        return new ClaudeCertificateReaderAdapter("clave-inventada-" + UUID.randomUUID(), "claude-opus-5-5",
                Duration.ofSeconds(10), "http://127.0.0.1:" + servidor.getAddress().getPort());
    }

    private static String evento(String nombre, Object datos) {
        return "event: " + nombre + "\ndata: " + JSON.writeValueAsString(datos) + "\n\n";
    }

    /** Un mensaje con streaming: un bloque de texto por trozo y el motivo de fin dado, que puede ser nulo. */
    private static String mensaje(String fin, String... trozos) {
        StringBuilder flujo = new StringBuilder(evento("message_start", Map.of("type", "message_start", "message",
                Map.of("id", "msg_prueba", "type", "message", "role", "assistant", "model", "claude-opus-5-5",
                        "content", List.of(), "usage", Map.of("input_tokens", 1200, "output_tokens", 1)))));
        for (int i = 0; i < trozos.length; i++) {
            flujo.append(evento("content_block_start", Map.of("type", "content_block_start", "index", i,
                            "content_block", Map.of("type", "text", "text", ""))))
                    .append(evento("content_block_delta", Map.of("type", "content_block_delta", "index", i,
                            "delta", Map.of("type", "text_delta", "text", trozos[i]))))
                    .append(evento("content_block_stop", Map.of("type", "content_block_stop", "index", i)));
        }
        Map<String, Object> delta = new HashMap<>();
        delta.put("stop_reason", fin);
        flujo.append(evento("message_delta", Map.of("type", "message_delta", "delta", delta,
                        "usage", Map.of("output_tokens", 300))))
                .append(evento("message_stop", Map.of("type", "message_stop")));
        return flujo.toString();
    }

    @Test
    @DisplayName("el JSON partido en dos bloques de texto se lee entero")
    void dosBloques() {
        String entera = extraccion("[" + PUNTO + "]");
        respuesta = mensaje("end_turn", entera.substring(0, 40), entera.substring(40));

        assertThat(lector().read(PdfDePrueba.conPaginas(1, "q"), UNIDADES).puntos()).hasSize(1);
    }

    @Test
    @DisplayName("sin motivo de fin la respuesta no está completa, y el fallo conserva los tokens")
    void sinMotivoDeFin() {
        respuesta = mensaje(null, extraccion("[" + PUNTO + "]"));

        assertThatThrownBy(() -> lector().read(PdfDePrueba.conPaginas(1, "q"), UNIDADES))
                .isInstanceOfSatisfying(CertificateReaderException.class, e -> {
                    assertThat(e.motivo()).isEqualTo(CertificateReadingFailure.RESPUESTA_INVALIDA);
                    assertThat(e.tokensEntrada()).isEqualTo(1200);
                    assertThat(e.tokensSalida()).isEqualTo(300);
                });
    }

    @Test
    @DisplayName("cortada por el tope de tokens, el fallo conserva los tokens que se cobraron")
    void topeDeTokens() {
        respuesta = mensaje("max_tokens", extraccion("[" + PUNTO + "]"));

        assertThatThrownBy(() -> lector().read(PdfDePrueba.conPaginas(1, "q"), UNIDADES))
                .isInstanceOfSatisfying(CertificateReaderException.class, e -> {
                    assertThat(e.motivo()).isEqualTo(CertificateReadingFailure.RESPUESTA_INVALIDA);
                    assertThat(e.tokensEntrada()).isEqualTo(1200);
                    assertThat(e.tokensSalida()).isEqualTo(300);
                });
    }

    @Test
    @DisplayName("un evento que no tiene la forma de un mensaje es una respuesta inválida, no un servicio caído")
    void eventoSinForma() {
        respuesta = "event: message_start\ndata: {\"type\": \"message_start\", \"message\": 42}\n\n";

        assertThatThrownBy(() -> lector().read(PdfDePrueba.conPaginas(1, "q"), UNIDADES))
                .isInstanceOfSatisfying(CertificateReaderException.class,
                        e -> assertThat(e.motivo()).isEqualTo(CertificateReadingFailure.RESPUESTA_INVALIDA));
    }

    @Test
    @DisplayName("unos tokens que no caben en un entero no se cuentan: quedan nulos")
    void tokensEnormes() {
        respuesta = mensaje("max_tokens", extraccion("[" + PUNTO + "]")).replace("\"input_tokens\":1200",
                "\"input_tokens\":3000000000");

        assertThat(respuesta).contains("3000000000");
        assertThatThrownBy(() -> lector().read(PdfDePrueba.conPaginas(1, "q"), UNIDADES))
                .isInstanceOfSatisfying(CertificateReaderException.class,
                        e -> assertThat(e.tokensEntrada()).isNull());
    }
}

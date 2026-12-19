package com.malphasos.malphasos.bootstrap.config.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Random;
import java.util.UUID;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Los topes de las subidas por HTTP de verdad (QA, V77): un servidor en un puerto, Tomcat partiendo la subida, y la
 * configuración de multipart del {@code application.yaml} de producción (el de las pruebas no la trae). MockMvc no
 * parte una subida, de modo que sin esto el tope de 20 MB nunca se ejerce. Comprueba que poner
 * {@code resolve-lazily} para el certificado deja las otras subidas —el logo, la foto de un equipo y la carga de
 * datos— respondiendo como antes. Archivos inventados; borra lo que inserta.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.security.enabled=true", "app.security.client-id=malphasos-api"})
@Import(TestcontainersConfiguration.class)
class UploadLimitsOverHttpTest {

    private static final int VEINTE_MB = 20 * 1024 * 1024;

    @LocalServerPort private int puerto;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private JwtDecoder jwtDecoder;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private UUID patron;

    @DynamicPropertySource
    static void multipartDeProduccion(DynamicPropertyRegistry registro) {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new FileSystemResource("src/main/resources/application.yaml"));
        Properties produccion = yaml.getObject();
        // keySet y no stringPropertyNames: este último calla las claves cuyo valor YAML no es un texto, como
        // «resolve-lazily: true».
        produccion.keySet().stream().map(String::valueOf).filter(clave -> clave.startsWith("spring.servlet.multipart."))
                .forEach(clave -> registro.add(clave, () -> produccion.getProperty(clave)));
    }

    @BeforeEach
    void preparar() throws Exception {
        when(jwtDecoder.decode(anyString())).thenAnswer(invocacion -> {
            Instant ahora = Instant.now();
            return Jwt.withTokenValue(invocacion.getArgument(0, String.class)).header("alg", "none")
                    .subject(UUID.randomUUID().toString())
                    .claim("resource_access", Map.of(RealmFixture.CLIENT_API, Map.of("roles",
                            List.of(ApiAuthority.SUPER_ADMIN_FULL))))
                    .issuedAt(ahora).expiresAt(ahora.plusSeconds(300)).build();
        });
        HttpResponse<String> creado = http.send(HttpRequest.newBuilder(uri("/v1/api/reference-standards"))
                .header("Authorization", "Bearer super").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"nombre": "Patrón de ejemplo HTTP", "serie": "HTTP-%d", "certificado": "CAL-1",
                         "vencimientoCertificado": "2027-03-31"}
                        """.formatted(System.nanoTime()))).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(creado.statusCode()).isEqualTo(201);
        patron = UUID.fromString(JsonPath.read(creado.body(), "$.id"));
    }

    @AfterEach
    void borrar() {
        jdbc.update("DELETE FROM lectura_certificado WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM archivo_certificado WHERE n_nombre_archivo LIKE 'qa-http-%'");
    }

    private URI uri(String ruta) {
        return URI.create("http://localhost:" + puerto + ruta);
    }

    /** Una subida de una sola parte, como la manda un navegador. */
    private HttpResponse<String> subir(String metodo, String ruta, String parte, String nombre, byte[] contenido)
            throws Exception {
        String limite = "----qa" + UUID.randomUUID();
        ByteArrayOutputStream cuerpo = new ByteArrayOutputStream(contenido.length + 512);
        cuerpo.write(("--" + limite + "\r\nContent-Disposition: form-data; name=\"" + parte + "\"; filename=\""
                + nombre + "\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        cuerpo.write(contenido);
        cuerpo.write(("\r\n--" + limite + "--\r\n").getBytes(StandardCharsets.UTF_8));

        return http.send(HttpRequest.newBuilder(uri(ruta)).timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer super")
                .header("Content-Type", "multipart/form-data; boundary=" + limite)
                .method(metodo, HttpRequest.BodyPublishers.ofByteArray(cuerpo.toByteArray())).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    /** Un PDF que abre, con una página, de exactamente esos bytes: el relleno es un flujo de bytes al azar. */
    static byte[] pdfDeTamano(int total) {
        int relleno = total - 1500;
        for (int intento = 0; intento < 6; intento++) {
            byte[] pdf = conRelleno(relleno);
            if (pdf.length == total) {
                return pdf;
            }
            relleno += total - pdf.length;
        }
        throw new IllegalStateException("No se llegó al tamaño pedido");
    }

    private static byte[] conRelleno(int bytes) {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            documento.addPage(new PDPage());
            COSStream flujo = documento.getDocument().createCOSStream();
            byte[] azar = new byte[bytes];
            new Random(19).nextBytes(azar);
            try (OutputStream crudo = flujo.createRawOutputStream()) {
                crudo.write(azar);
            }
            documento.getDocumentCatalog().getCOSObject().setItem(COSName.getPDFName("QaRelleno"), flujo);
            documento.save(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void imprimir(String caso, HttpResponse<String> respuesta) {
        System.out.println("QA-HTTP " + caso + " -> " + respuesta.statusCode() + " "
                + respuesta.headers().firstValue("Content-Type").orElse("-") + " "
                + respuesta.body().replaceAll("\"timestamp\":\"[^\"]*\"", "\"timestamp\":…"));
    }

    @Test
    @DisplayName("el certificado: 20 MB exactos se guardan; un byte más responde 413 ERR_EQUIPMENT_033")
    void elCertificado() throws Exception {
        String ruta = "/v1/api/reference-standards/" + patron + "/certificate-readings?leer=false";

        HttpResponse<String> justo = subir("POST", ruta, "archivo", "qa-http-justo.pdf", pdfDeTamano(VEINTE_MB));
        imprimir("certificado 20 MB", justo);
        assertThat(justo.statusCode()).isEqualTo(201);
        assertThat((Integer) JsonPath.read(justo.body(), "$.archivo.tamanoBytes")).isEqualTo(VEINTE_MB);

        HttpResponse<String> pasado = subir("POST", ruta, "archivo", "qa-http-pasado.pdf", new byte[VEINTE_MB + 1]);
        imprimir("certificado 20 MB + 1", pasado);
        assertThat(pasado.statusCode()).isEqualTo(413);
        assertThat((String) JsonPath.read(pasado.body(), "$.code")).isEqualTo("ERR_EQUIPMENT_033");
    }

    @Test
    @DisplayName("el logo, la foto y la carga de datos siguen respondiendo 413 pasado el tope, y su propio tope igual")
    void lasOtrasSubidas() throws Exception {
        byte[] grande = new byte[VEINTE_MB + 1];
        byte[] seiscientosKb = new byte[600 * 1024];

        HttpResponse<String> logo = subir("PATCH", "/v1/api/company/logo", "archivo", "logo.png", grande);
        imprimir("logo 20 MB + 1", logo);
        HttpResponse<String> foto = subir("PATCH", "/v1/api/client-equipments/" + UUID.randomUUID() + "/photo",
                "archivo", "foto.png", grande);
        imprimir("foto 20 MB + 1", foto);
        HttpResponse<String> carga = subir("POST", "/v1/api/data-loads/validation", "archivos", "carga.zip", grande);
        imprimir("carga 20 MB + 1", carga);

        assertThat(List.of(logo.statusCode(), foto.statusCode(), carga.statusCode())).containsOnly(413);

        HttpResponse<String> logoPesado = subir("PATCH", "/v1/api/company/logo", "archivo", "logo.png",
                seiscientosKb);
        imprimir("logo 600 KB", logoPesado);
        HttpResponse<String> fotoPesada = subir("PATCH", "/v1/api/client-equipments/" + UUID.randomUUID()
                + "/photo", "archivo", "foto.png", seiscientosKb);
        imprimir("foto 600 KB", fotoPesada);
        HttpResponse<String> cargaRara = subir("POST", "/v1/api/data-loads/validation", "archivos", "carga.zip",
                seiscientosKb);
        imprimir("carga 600 KB", cargaRara);
        assertThat(logoPesado.statusCode()).isEqualTo(400);
        assertThat(fotoPesada.statusCode()).isIn(400, 404);
        assertThat(cargaRara.statusCode()).isLessThan(500);
    }
}

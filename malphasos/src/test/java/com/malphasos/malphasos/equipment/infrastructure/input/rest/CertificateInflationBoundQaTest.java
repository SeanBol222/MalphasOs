package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/**
 * El tope de inflado de los flujos de objetos (QA, V77, bomba de descompresión): justo por debajo de los 64 MB un PDF
 * se acepta, justo por encima se rechaza con 400 ERR_EQUIPMENT_031, y un PDF honrado con flujos de objetos y muchas
 * páginas sigue entrando. También las formas de escribir el mismo flujo que el medidor tiene que reconocer. Todo
 * inventado; borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CertificateInflationBoundQaTest {

    private static final long MB = 1024L * 1024;

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    private UUID patron;
    private final List<String> huellas = new ArrayList<>();

    @BeforeEach
    void unPatron() throws Exception {
        String creado = mockMvc.perform(post("/v1/api/reference-standards").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "Patrón de ejemplo tope", "serie": "INFL-%d", "certificado": "CAL-1",
                                 "vencimientoCertificado": "2027-03-31"}
                                """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        patron = UUID.fromString(JsonPath.read(creado, "$.id"));
    }

    @AfterEach
    void borrar() {
        jdbc.update("DELETE FROM lectura_certificado WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", patron);
        for (String huella : huellas) {
            jdbc.update("DELETE FROM archivo_certificado WHERE k_huella = ?", huella);
        }
    }

    /**
     * Catálogo normal; las páginas en un /ObjStm cuyo contenido empieza con {@code relleno} bytes en blanco.
     * {@code forma}: «normal» (/FlateDecode), «abreviado» ([/Fl]), «hex» ([/ASCIIHexDecode /FlateDecode]) o
     * «diccionarioLargo» (el /Type y el /Filter a más de 4 KB del «stream»).
     */
    static byte[] conFlujoDeObjetos(long relleno, String forma) {
        try {
            String paginas = "<< /Type /Pages /Kids [5 0 R] /Count 1 >>\n";
            String pagina = "<< /Type /Page /Parent 4 0 R /MediaBox [0 0 612 792] >>\n";
            String cabecera = "4 " + relleno + " 5 " + (relleno + paginas.length()) + " ";
            ByteArrayOutputStream comprimido = new ByteArrayOutputStream();
            try (DeflaterOutputStream z = new DeflaterOutputStream(comprimido, new Deflater(9), 1 << 16)) {
                z.write(cabecera.getBytes(StandardCharsets.US_ASCII));
                byte[] blancos = new byte[1 << 20];
                Arrays.fill(blancos, (byte) ' ');
                for (long escrito = 0; escrito < relleno; escrito += blancos.length) {
                    z.write(blancos, 0, (int) Math.min(blancos.length, relleno - escrito));
                }
                z.write((paginas + pagina).getBytes(StandardCharsets.US_ASCII));
            }
            byte[] flujo = comprimido.toByteArray();
            String filtro = "/Filter /FlateDecode";
            String antes = "";
            switch (forma) {
                case "abreviado" -> filtro = "/Filter [/Fl]";
                case "hex" -> {
                    filtro = "/Filter [/ASCIIHexDecode /FlateDecode]";
                    flujo = (HexFormat.of().formatHex(flujo) + ">").getBytes(StandardCharsets.US_ASCII);
                }
                case "diccionarioLargo" -> antes = " /QaRelleno (" + "x".repeat(5000) + ")";
                default -> { }
            }

            ByteArrayOutputStream pdf = new ByteArrayOutputStream();
            pdf.write("%PDF-1.7\n%\u00e2\u00e3\n".getBytes(StandardCharsets.ISO_8859_1));
            long uno = pdf.size();
            pdf.write("1 0 obj\n<< /Type /Catalog /Pages 4 0 R >>\nendobj\n".getBytes(StandardCharsets.US_ASCII));
            long dos = pdf.size();
            pdf.write(("2 0 obj\n<< /Type /ObjStm /N 2 /First " + cabecera.length() + " " + filtro + antes
                    + " /Length " + flujo.length + " >>\nstream\n").getBytes(StandardCharsets.US_ASCII));
            pdf.write(flujo);
            pdf.write("\nendstream\nendobj\n".getBytes(StandardCharsets.US_ASCII));
            long tres = pdf.size();
            ByteArrayOutputStream filas = new ByteArrayOutputStream();
            fila(filas, 0, 0, 65535);
            fila(filas, 1, uno, 0);
            fila(filas, 1, dos, 0);
            fila(filas, 1, tres, 0);
            fila(filas, 2, 2, 0);
            fila(filas, 2, 2, 1);
            pdf.write(("3 0 obj\n<< /Type /XRef /Size 6 /W [1 4 2] /Root 1 0 R /Length " + filas.size()
                    + " >>\nstream\n").getBytes(StandardCharsets.US_ASCII));
            pdf.write(filas.toByteArray());
            pdf.write(("\nendstream\nendobj\nstartxref\n" + tres + "\n%%EOF\n").getBytes(StandardCharsets.US_ASCII));
            return pdf.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void fila(ByteArrayOutputStream filas, int tipo, long campo2, int campo3) {
        filas.write(tipo);
        for (int corrimiento = 24; corrimiento >= 0; corrimiento -= 8) {
            filas.write((int) (campo2 >>> corrimiento) & 0xff);
        }
        filas.write((campo3 >>> 8) & 0xff);
        filas.write(campo3 & 0xff);
    }

    private int subir(byte[] pdf, String caso) throws Exception {
        huellas.add(CertificateFile.huellaDe(pdf));
        long inicio = System.nanoTime();
        int estado = mockMvc.perform(multipart("/v1/api/reference-standards/" + patron + "/certificate-readings")
                        .file(new MockMultipartFile("archivo", "c.pdf", "application/pdf", pdf))
                        .param("leer", "false"))
                .andReturn().getResponse().getStatus();
        System.out.println("QA-TOPE " + caso + ": " + pdf.length + " bytes -> " + estado + " en "
                + (System.nanoTime() - inicio) / 1_000_000 + " ms");
        return estado;
    }

    @Test
    @DisplayName("un flujo de objetos que se infla a 63 MB, bajo el tope de 64, se acepta")
    void justoDebajo() throws Exception {
        assertThat(subir(conFlujoDeObjetos(63 * MB, "normal"), "63 MB")).isEqualTo(201);
    }

    @Test
    @DisplayName("uno que se infla a 65 MB, sobre el tope, responde 400 sin abrirlo")
    void justoEncima() throws Exception {
        assertThat(subir(conFlujoDeObjetos(65 * MB, "normal"), "65 MB")).isEqualTo(400);
    }

    @Test
    @DisplayName("un PDF honrado de 30 páginas guardado con flujos de objetos comprimidos se acepta")
    void honrado() throws Exception {
        assertThat(subir(PdfDePrueba.conPaginas(30, "honrado-con-flujos"), "honrado 30 páginas")).isEqualTo(201);
    }

    @ParameterizedTest(name = "escrito «{0}», la bomba de 2 GB responde 400 y la aplicación sigue")
    @ValueSource(strings = {"abreviado", "hex", "diccionarioLargo"})
    @DisplayName("la misma bomba escrita de otra manera también se rechaza")
    void otrasFormas(String forma) throws Exception {
        byte[] bomba = conFlujoDeObjetos(2048 * MB, forma);
        long inicio = System.nanoTime();
        int estado = subir(bomba, "bomba " + forma);
        assertThat(estado).isEqualTo(400);
        // En un segundo, con la memoria que tenga la máquina, y sin guardar nada.
        assertThat((System.nanoTime() - inicio) / 1_000_000L).isLessThan(5_000);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM archivo_certificado WHERE k_huella = ?", Integer.class,
                CertificateFile.huellaDe(bomba))).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lectura_certificado WHERE k_id_equipo_patron = ?",
                Integer.class, patron)).isZero();
        mockMvc.perform(get("/v1/api/reference-standards/certificate-reading")).andExpect(status().isOk());
    }
}

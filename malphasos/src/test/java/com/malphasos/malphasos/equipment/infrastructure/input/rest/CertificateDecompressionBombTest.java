package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Un PDF bomba de descompresión (QA, V77): pocos megas que se inflan a gigas en el flujo de objetos donde viven las
 * páginas, que es lo que hay que abrir para contarlas. Subido sin leer, tiene que responder 400 ERR_EQUIPMENT_031 en
 * segundos, sin guardar nada y con la aplicación respondiendo después. Se corre con poca memoria
 * ({@code -DargLine=-Xmx384m}) para que un inflado entero en memoria se note. Inventado; borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CertificateDecompressionBombTest {

    private static final long INFLADO = 4L * 1024 * 1024 * 1024;

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    private UUID patron;

    @AfterEach
    void borrar() {
        jdbc.update("DELETE FROM lectura_certificado WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", patron);
    }

    /** Catálogo normal; las páginas en un /ObjStm cuyo contenido empieza con {@code inflado} bytes de relleno. */
    static byte[] bomba(long inflado) {
        try {
            String paginas = "<< /Type /Pages /Kids [5 0 R] /Count 1 >>\n";
            String pagina = "<< /Type /Page /Parent 4 0 R /MediaBox [0 0 612 792] >>\n";
            String cabecera = "4 " + inflado + " 5 " + (inflado + paginas.length()) + " ";
            ByteArrayOutputStream comprimido = new ByteArrayOutputStream();
            try (DeflaterOutputStream z = new DeflaterOutputStream(comprimido, new Deflater(9), 1 << 16)) {
                z.write(cabecera.getBytes(StandardCharsets.US_ASCII));
                byte[] blancos = new byte[1 << 20];
                Arrays.fill(blancos, (byte) ' ');
                for (long escrito = 0; escrito < inflado; escrito += blancos.length) {
                    z.write(blancos, 0, (int) Math.min(blancos.length, inflado - escrito));
                }
                z.write((paginas + pagina).getBytes(StandardCharsets.US_ASCII));
            }
            byte[] flujo = comprimido.toByteArray();

            ByteArrayOutputStream pdf = new ByteArrayOutputStream();
            pdf.write("%PDF-1.7\n%\u00e2\u00e3\n".getBytes(StandardCharsets.ISO_8859_1));
            long uno = pdf.size();
            pdf.write("1 0 obj\n<< /Type /Catalog /Pages 4 0 R >>\nendobj\n".getBytes(StandardCharsets.US_ASCII));
            long dos = pdf.size();
            pdf.write(("2 0 obj\n<< /Type /ObjStm /N 2 /First " + cabecera.length() + " /Filter /FlateDecode /Length "
                    + flujo.length + " >>\nstream\n").getBytes(StandardCharsets.US_ASCII));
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

    @Test
    @DisplayName("una bomba de descompresión sin leer responde 400 ERR_EQUIPMENT_031 en segundos y la aplicación sigue")
    void bomba() throws Exception {
        String creado = mockMvc.perform(post("/v1/api/reference-standards").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "Patrón de ejemplo bomba", "serie": "BOMBA-%d", "certificado": "CAL-1",
                                 "vencimientoCertificado": "2027-03-31"}
                                """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        patron = UUID.fromString(JsonPath.read(creado, "$.id"));
        byte[] pdf = bomba(INFLADO);
        System.out.println("QA-BOMBA " + pdf.length + " bytes que se inflan a " + INFLADO);

        long inicio = System.nanoTime();
        mockMvc.perform(multipart("/v1/api/reference-standards/" + patron + "/certificate-readings")
                        .file(new MockMultipartFile("archivo", "bomba.pdf", "application/pdf", pdf))
                        .param("leer", "false"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_031"));
        long segundos = (System.nanoTime() - inicio) / 1_000_000_000L;
        System.out.println("QA-BOMBA respondió en " + segundos + " s");

        assertThat(segundos).isLessThan(30);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lectura_certificado WHERE k_id_equipo_patron = ?",
                Integer.class, patron)).isZero();
        mockMvc.perform(get("/v1/api/reference-standards/certificate-reading")).andExpect(status().isOk());
    }
}

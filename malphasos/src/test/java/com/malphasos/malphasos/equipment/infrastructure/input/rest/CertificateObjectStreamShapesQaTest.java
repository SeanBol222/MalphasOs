package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
 * Formas de PDF que el medidor de flujos de objetos tiene que tratar bien (QA, V77): una tabla de referencias en flujo
 * que se infla a 1 GB, un flujo de objetos sin «endstream» al final del archivo, y un PDF honrado cuyo flujo de contenido
 * lleva dentro unos bytes que parecen un objeto (el medidor salta los datos de un flujo por su /Length). Inventado;
 * borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CertificateObjectStreamShapesQaTest {

    private static final long MB = 1024L * 1024;

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    private UUID patron;
    private final List<String> huellas = new ArrayList<>();

    @BeforeEach
    void unPatron() throws Exception {
        String creado = mockMvc.perform(post("/v1/api/reference-standards").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "Patrón de ejemplo formas", "serie": "FORMA-%d", "certificado": "CAL-1",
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

    private static byte[] deflate(byte[] inicio, long ceros, byte relleno) {
        ByteArrayOutputStream comprimido = new ByteArrayOutputStream();
        try (DeflaterOutputStream z = new DeflaterOutputStream(comprimido, new Deflater(9), 1 << 16)) {
            z.write(inicio);
            byte[] bloque = new byte[1 << 20];
            Arrays.fill(bloque, relleno);
            for (long escrito = 0; escrito < ceros; escrito += bloque.length) {
                z.write(bloque, 0, (int) Math.min(bloque.length, ceros - escrito));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return comprimido.toByteArray();
    }

    private static void fila(ByteArrayOutputStream filas, int tipo, long campo2, int campo3) {
        filas.write(tipo);
        for (int corrimiento = 24; corrimiento >= 0; corrimiento -= 8) {
            filas.write((int) (campo2 >>> corrimiento) & 0xff);
        }
        filas.write((campo3 >>> 8) & 0xff);
        filas.write(campo3 & 0xff);
    }

    /**
     * Catálogo y páginas en un flujo de objetos pequeño, y la tabla de referencias en flujo, con {@code relleno} ceros de
     * más al final de sus filas, comprimida. {@code conEndstream} falso quita la palabra del flujo de objetos.
     */
    static byte[] conTablaEnFlujo(long relleno, boolean conEndstream) {
        try {
            String paginas = "<< /Type /Pages /Kids [5 0 R] /Count 1 >>\n";
            String pagina = "<< /Type /Page /Parent 4 0 R /MediaBox [0 0 612 792] >>\n";
            String cabecera = "4 0 5 " + paginas.length() + " ";
            byte[] objetos = deflate((cabecera + paginas + pagina).getBytes(StandardCharsets.US_ASCII), 0, (byte) 0);
            ByteArrayOutputStream pdf = new ByteArrayOutputStream();
            pdf.write("%PDF-1.7\n%\u00e2\u00e3\n".getBytes(StandardCharsets.ISO_8859_1));
            long uno = pdf.size();
            pdf.write("1 0 obj\n<< /Type /Catalog /Pages 4 0 R >>\nendobj\n".getBytes(StandardCharsets.US_ASCII));
            long dos = pdf.size();
            pdf.write(("2 0 obj\n<< /Type /ObjStm /N 2 /First " + cabecera.length() + " /Filter /FlateDecode /Length "
                    + objetos.length + " >>\nstream\n").getBytes(StandardCharsets.US_ASCII));
            pdf.write(objetos);
            pdf.write((conEndstream ? "\nendstream\nendobj\n" : "\nendobj\n").getBytes(StandardCharsets.US_ASCII));
            long tres = pdf.size();
            ByteArrayOutputStream filas = new ByteArrayOutputStream();
            fila(filas, 0, 0, 65535);
            fila(filas, 1, uno, 0);
            fila(filas, 1, dos, 0);
            fila(filas, 1, tres, 0);
            fila(filas, 2, 2, 0);
            fila(filas, 2, 2, 1);
            byte[] tabla = deflate(filas.toByteArray(), relleno, (byte) 0);
            pdf.write(("3 0 obj\n<< /Type /XRef /Size 6 /W [1 4 2] /Root 1 0 R /Filter /FlateDecode /Length "
                    + tabla.length + " >>\nstream\n").getBytes(StandardCharsets.US_ASCII));
            pdf.write(tabla);
            pdf.write(("\nendstream\nendobj\nstartxref\n" + tres + "\n%%EOF\n").getBytes(StandardCharsets.US_ASCII));
            return pdf.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * La tabla de referencias primero y, al final del archivo, el flujo de objetos con las páginas y {@code relleno}
     * blancos delante, comprimido, con su /Length y sin «endstream» ni nada detrás: no hay dónde termine.
     */
    static byte[] objetosAlFinalSinEndstream(long relleno) {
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
            byte[] objetos = comprimido.toByteArray();
            ByteArrayOutputStream pdf = new ByteArrayOutputStream();
            pdf.write("%PDF-1.7\n%\u00e2\u00e3\n".getBytes(StandardCharsets.ISO_8859_1));
            long uno = pdf.size();
            pdf.write("1 0 obj\n<< /Type /Catalog /Pages 4 0 R >>\nendobj\n".getBytes(StandardCharsets.US_ASCII));
            long tres = pdf.size();
            String antes = "3 0 obj\n<< /Type /XRef /Size 6 /W [1 4 2] /Root 1 0 R /Length 42 >>\nstream\n";
            String despues = "\nendstream\nendobj\n";
            long dos = tres + antes.length() + 42 + despues.length();
            ByteArrayOutputStream filas = new ByteArrayOutputStream();
            fila(filas, 0, 0, 65535);
            fila(filas, 1, uno, 0);
            fila(filas, 1, dos, 0);
            fila(filas, 1, tres, 0);
            fila(filas, 2, 2, 0);
            fila(filas, 2, 2, 1);
            pdf.write(antes.getBytes(StandardCharsets.US_ASCII));
            pdf.write(filas.toByteArray());
            pdf.write(despues.getBytes(StandardCharsets.US_ASCII));
            pdf.write(("2 0 obj\n<< /Type /ObjStm /N 2 /First " + cabecera.length() + " /Filter /FlateDecode /Length "
                    + objetos.length + " >>\nstream\n").getBytes(StandardCharsets.US_ASCII));
            pdf.write(objetos);
            pdf.write(("\nstartxref\n" + tres + "\n%%EOF\n").getBytes(StandardCharsets.US_ASCII));
            return pdf.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Un PDF de tabla clásica cuyo flujo de contenido, sin comprimir, lleva dentro bytes que parecen un objeto. */
    static byte[] contenidoQuePareceObjeto() {
        String datos = "% 9 0 obj << /Type /ObjStm /N 1 /First 0 /Filter /Crypt /Length 5 >> stream\n"
                + "BT /F1 12 Tf 72 700 Td (Hoja de ejemplo) Tj ET\n";
        List<String> objetos = List.of(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R >>",
                "<< /Length " + datos.length() + " >>\nstream\n" + datos + "\nendstream");
        StringBuilder pdf = new StringBuilder("%PDF-1.7\n");
        List<Integer> posiciones = new ArrayList<>();
        for (int i = 0; i < objetos.size(); i++) {
            posiciones.add(pdf.length());
            pdf.append(i + 1).append(" 0 obj\n").append(objetos.get(i)).append("\nendobj\n");
        }
        int xref = pdf.length();
        pdf.append("xref\n0 ").append(objetos.size() + 1).append("\n0000000000 65535 f \n");
        for (int posicion : posiciones) {
            pdf.append(String.format("%010d 00000 n \n", posicion));
        }
        pdf.append("trailer\n<< /Size ").append(objetos.size() + 1).append(" /Root 1 0 R >>\nstartxref\n")
                .append(xref).append("\n%%EOF\n");
        return pdf.toString().getBytes(StandardCharsets.US_ASCII);
    }

    private int subir(byte[] pdf) throws Exception {
        huellas.add(CertificateFile.huellaDe(pdf));
        return mockMvc.perform(multipart("/v1/api/reference-standards/" + patron + "/certificate-readings")
                        .file(new MockMultipartFile("archivo", "c.pdf", "application/pdf", pdf))
                        .param("leer", "false"))
                .andReturn().getResponse().getStatus();
    }

    private int guardados(byte[] pdf) {
        return jdbc.queryForObject("SELECT count(*) FROM archivo_certificado WHERE k_huella = ?", Integer.class,
                CertificateFile.huellaDe(pdf));
    }

    @Test
    @DisplayName("una tabla de referencias en flujo que se infla a 1 GB responde 400 en segundos y no guarda nada")
    void tablaDeReferenciasBomba() throws Exception {
        byte[] pdf = conTablaEnFlujo(1024 * MB, true);
        long inicio = System.nanoTime();

        assertThat(subir(pdf)).isEqualTo(400);
        assertThat((System.nanoTime() - inicio) / 1_000_000L).isLessThan(5_000);
        assertThat(guardados(pdf)).isZero();
    }

    @Test
    @DisplayName("la misma tabla sin inflar entra: la forma es honrada")
    void tablaDeReferenciasHonrada() throws Exception {
        assertThat(subir(conTablaEnFlujo(0, true))).isEqualTo(201);
    }

    @Test
    @DisplayName("un flujo de objetos sin «endstream» sigue midiéndose: la bomba sin la palabra también se rechaza")
    void bombaSinEndstreamConOtroFlujoDetras() throws Exception {
        byte[] pdf = conTablaEnFlujo(0, false);
        assertThat(subir(pdf)).isEqualTo(201);
        byte[] bomba = objetosAlFinalSinEndstream(1024 * MB);
        long inicio = System.nanoTime();

        assertThat(subir(bomba)).isEqualTo(400);
        assertThat((System.nanoTime() - inicio) / 1_000_000L).isLessThan(5_000);
        assertThat(guardados(bomba)).isZero();
    }

    @Test
    @DisplayName("un flujo de contenido con bytes que parecen un objeto se salta por su /Length: el PDF honrado entra")
    void datosQueParecenUnObjeto() throws Exception {
        assertThat(subir(contenidoQuePareceObjeto())).isEqualTo(201);
    }
}

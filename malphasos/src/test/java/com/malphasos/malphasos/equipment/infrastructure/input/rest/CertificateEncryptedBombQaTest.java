package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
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
 * Un PDF cifrado con restricciones del dueño cuyos flujos de objetos se inflan por encima del tope (QA, V77): sus datos
 * están cifrados, así que solo se pueden medir después de abrirlo. Tiene que responder 400 ERR_EQUIPMENT_031 sin
 * guardar nada; uno igual pero pequeño, 201. Inventado; borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CertificateEncryptedBombQaTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    private UUID patron;
    private String huella;

    @AfterEach
    void borrar() {
        jdbc.update("DELETE FROM lectura_certificado WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM archivo_certificado WHERE k_huella = ?", huella);
    }

    /**
     * Generados con qpdf a partir de un PDF inventado de una página con un objeto que lleva un texto de 100 MB (o de 1 KB)
     * de letras «a»: «--object-streams=generate --encrypt '' duenio 256 --print=none». El texto va comprimido dentro de un
     * flujo de objetos cifrado con AES-256; el archivo pesa unos 100 KB. Sin contraseña de apertura.
     */
    private static byte[] recurso(String nombre) throws IOException {
        try (var entrada = CertificateEncryptedBombQaTest.class.getResourceAsStream("/certificados-de-prueba/" + nombre)) {
            return entrada.readAllBytes();
        }
    }

    private int subir(byte[] pdf) throws Exception {
        String creado = mockMvc.perform(post("/v1/api/reference-standards").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "Patrón de ejemplo cifrado", "serie": "CIF-%d", "certificado": "CAL-1",
                                 "vencimientoCertificado": "2027-03-31"}
                                """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        patron = UUID.fromString(JsonPath.read(creado, "$.id"));
        huella = CertificateFile.huellaDe(pdf);
        long inicio = System.nanoTime();
        int estado = mockMvc.perform(multipart("/v1/api/reference-standards/" + patron + "/certificate-readings")
                        .file(new MockMultipartFile("archivo", "c.pdf", "application/pdf", pdf))
                        .param("leer", "false"))
                .andReturn().getResponse().getStatus();
        System.out.println("QA-CIFRADO " + pdf.length + " bytes -> " + estado + " en "
                + (System.nanoTime() - inicio) / 1_000_000 + " ms; contiene /ObjStm: "
                + new String(pdf, StandardCharsets.ISO_8859_1).contains("/ObjStm"));
        return estado;
    }

    @Test
    @DisplayName("cifrado con un flujo de objetos que se infla a 100 MB: 400, medido después de abrirlo, sin guardar nada")
    void bombaCifrada() throws Exception {
        assertThat(subir(recurso("cifrado-flujo-de-objetos-100MB.pdf"))).isEqualTo(400);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM archivo_certificado WHERE k_huella = ?", Integer.class,
                huella)).isZero();
    }

    @Test
    @DisplayName("el mismo cifrado con un texto pequeño se acepta")
    void cifradoPequeno() throws Exception {
        assertThat(subir(recurso("cifrado-flujo-de-objetos-1KB.pdf"))).isEqualTo(201);
    }
}

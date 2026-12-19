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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
 * páginas sigue entrando. También las formas de escribir el mismo flujo que el medidor tiene que reconocer —las que
 * PDFBox lee igual aunque el archivo diga otra cosa—, y la tabla de referencias rota que PDFBox repara. Todo
 * inventado; borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CertificateInflationBoundBypassQaTest {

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

    private int subir(byte[] pdf) throws Exception {
        huellas.add(CertificateFile.huellaDe(pdf));
        return mockMvc.perform(multipart("/v1/api/reference-standards/" + patron + "/certificate-readings")
                        .file(new MockMultipartFile("archivo", "c.pdf", "application/pdf", pdf))
                        .param("leer", "false"))
                .andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("un flujo de objetos que se infla a 63 MB, bajo el tope de 64, se acepta")
    void justoDebajo() throws Exception {
        assertThat(subir(PdfDePrueba.conFlujoDeObjetos(63 * MB, "normal"))).isEqualTo(201);
    }

    @Test
    @DisplayName("uno que se infla a 65 MB, sobre el tope, responde 400 sin abrirlo")
    void justoEncima() throws Exception {
        assertThat(subir(PdfDePrueba.conFlujoDeObjetos(65 * MB, "normal"))).isEqualTo(400);
    }

    @Test
    @DisplayName("un PDF honrado de 30 páginas guardado con flujos de objetos comprimidos se acepta")
    void honrado() throws Exception {
        assertThat(subir(PdfDePrueba.conPaginas(30, "honrado-con-flujos"))).isEqualTo(201);
    }

    @ParameterizedTest(name = "escrito «{0}», la bomba de 1 GB responde 400 y la aplicación sigue")
    @ValueSource(strings = {"sinTipo", "tipoRef", "endobjPegado", "comentarioAntesDeObj", "sinReferencias",
            "sinReferenciasNiTipo"})
    @DisplayName("la misma bomba escrita de otra manera, o con la tabla de referencias rota, también se rechaza")
    void otrasFormas(String forma) throws Exception {
        byte[] bomba = PdfDePrueba.conFlujoDeObjetos(1024 * MB, forma);
        long inicio = System.nanoTime();
        int estado = subir(bomba);
        assertThat(estado).isEqualTo(400);
        // En un segundo, con la memoria que tenga la máquina, y sin guardar nada.
        assertThat((System.nanoTime() - inicio) / 1_000_000L).isLessThan(5_000);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM archivo_certificado WHERE k_huella = ?", Integer.class,
                CertificateFile.huellaDe(bomba))).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lectura_certificado WHERE k_id_equipo_patron = ?",
                Integer.class, patron)).isZero();
        mockMvc.perform(get("/v1/api/reference-standards/certificate-reading")).andExpect(status().isOk());
    }

    @ParameterizedTest(name = "escrito «{0}», un flujo de objetos honrado se acepta")
    @ValueSource(strings = {"normal", "abreviado", "hex", "diccionarioLargo", "sinTipo", "tipoRef", "endobjPegado",
            "comentarioAntesDeObj", "sinReferencias"})
    @DisplayName("las mismas formas, sin bomba, entran: también un flujo de objetos sin /Type y una tabla rota")
    void honradoEscritoDeOtraManera(String forma) throws Exception {
        assertThat(subir(PdfDePrueba.conFlujoDeObjetos(1024, forma))).isEqualTo(201);
    }
}

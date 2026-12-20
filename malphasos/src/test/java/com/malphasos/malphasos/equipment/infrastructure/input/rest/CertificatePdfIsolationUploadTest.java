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
import org.springframework.mock.web.MockHttpServletResponse;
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
 * Subir el PDF de un certificado cuando PDFBox lo abre en un proceso aparte, con 256 MB y 20 s (V77): toda bomba de
 * descompresión que QA y el constructor escribieron —la de 4 GB, las tres formas del filtro, las cuatro de la cabecera
 * y el tipo, la tabla de referencias rota y la cifrada con restricciones del dueño— responde 400 ERR_EQUIPMENT_031
 * dentro del tiempo, sin guardar nada, y la aplicación sigue respondiendo. Las mismas formas sin bomba entran, y un
 * flujo de objetos honrado de 200 MB también: el tope ya no es una cuenta de bytes sino la memoria del hijo. Todo
 * inventado; borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CertificatePdfIsolationUploadTest {

    private static final long MB = 1024L * 1024;

    /** El tiempo máximo del hijo, más el arranque de la petición. */
    private static final long TIEMPO_MAXIMO_MS = 20_000;

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    private UUID patron;
    private final List<String> huellas = new ArrayList<>();

    @BeforeEach
    void unPatron() throws Exception {
        String creado = mockMvc.perform(post("/v1/api/reference-standards").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "Patrón de ejemplo aislado", "serie": "AISL-%d", "certificado": "CAL-1",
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

    private MockHttpServletResponse subir(byte[] pdf) throws Exception {
        huellas.add(CertificateFile.huellaDe(pdf));
        return mockMvc.perform(multipart("/v1/api/reference-standards/" + patron + "/certificate-readings")
                        .file(new MockMultipartFile("archivo", "c.pdf", "application/pdf", pdf))
                        .param("leer", "false"))
                .andReturn().getResponse();
    }

    private void seRechazaSinGuardar(byte[] bomba) throws Exception {
        long inicio = System.nanoTime();
        MockHttpServletResponse respuesta = subir(bomba);

        assertThat(respuesta.getStatus()).isEqualTo(400);
        assertThat((String) JsonPath.read(respuesta.getContentAsString(), "$.code")).isEqualTo("ERR_EQUIPMENT_031");
        assertThat((System.nanoTime() - inicio) / 1_000_000L).isLessThan(TIEMPO_MAXIMO_MS);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM archivo_certificado WHERE k_huella = ?", Integer.class,
                CertificateFile.huellaDe(bomba))).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lectura_certificado WHERE k_id_equipo_patron = ?",
                Integer.class, patron)).isZero();
        // La aplicación sigue: responde, y el siguiente PDF se abre.
        mockMvc.perform(get("/v1/api/reference-standards/certificate-reading")).andExpect(status().isOk());
        assertThat(subir(PdfDePrueba.conPaginas(1, "despues-" + UUID.randomUUID())).getStatus()).isEqualTo(201);
    }

    @ParameterizedTest(name = "escrita «{0}», la bomba de 1 GB responde 400 y la aplicación sigue")
    @ValueSource(strings = {"normal", "abreviado", "hex", "diccionarioLargo", "sinTipo", "tipoRef", "endobjPegado",
            "comentarioAntesDeObj", "sinReferencias", "sinReferenciasNiTipo", "cifrado"})
    @DisplayName("una bomba de 1 GB, como se escriba, con la tabla rota o cifrada, se rechaza sin guardar nada")
    void bombas(String forma) throws Exception {
        seRechazaSinGuardar(PdfDePrueba.conFlujoDeObjetos(1024 * MB, forma));
    }

    @Test
    @DisplayName("la bomba de 4 GB se rechaza igual")
    void bombaDeCuatroGigas() throws Exception {
        seRechazaSinGuardar(PdfDePrueba.bombaDeDescompresion(4096 * MB));
    }

    @Test
    @DisplayName("un flujo de objetos que se infla a más memoria de la que tiene el hijo, 300 MB, se rechaza")
    void masQueLaMemoriaDelHijo() throws Exception {
        seRechazaSinGuardar(PdfDePrueba.conFlujoDeObjetos(300 * MB, "normal"));
    }

    @ParameterizedTest(name = "escrito «{0}», un flujo de objetos honrado se acepta")
    @ValueSource(strings = {"normal", "abreviado", "hex", "diccionarioLargo", "sinTipo", "tipoRef", "endobjPegado",
            "comentarioAntesDeObj", "sinReferencias", "cifrado"})
    @DisplayName("las mismas formas sin bomba entran: sin /Type, con la tabla rota que PDFBox repara, o cifradas")
    void honrados(String forma) throws Exception {
        assertThat(subir(PdfDePrueba.conFlujoDeObjetos(1024, forma)).getStatus()).isEqualTo(201);
    }

    @Test
    @DisplayName("flujos de objetos honrados que se inflan a 63 y a 200 MB caben en la memoria del hijo y entran")
    void grandesYHonrados() throws Exception {
        assertThat(subir(PdfDePrueba.conFlujoDeObjetos(63 * MB, "normal")).getStatus()).isEqualTo(201);
        assertThat(subir(PdfDePrueba.conFlujoDeObjetos(200 * MB, "normal")).getStatus()).isEqualTo(201);
    }

    @Test
    @DisplayName("un PDF honrado de 30 páginas guardado con flujos de objetos comprimidos se acepta")
    void treintaPaginas() throws Exception {
        assertThat(subir(PdfDePrueba.conPaginas(30, "honrado-con-flujos")).getStatus()).isEqualTo(201);
    }

    @Test
    @DisplayName("uno con restricciones del dueño se acepta")
    void conRestricciones() throws Exception {
        assertThat(subir(PdfDePrueba.cifradoSinContrasenaDeApertura()).getStatus()).isEqualTo(201);
    }

    @Test
    @DisplayName("uno que pide contraseña para abrirse, 400 ERR_EQUIPMENT_031")
    void conContrasena() throws Exception {
        MockHttpServletResponse respuesta = subir(PdfDePrueba.cifradoConContrasena());

        assertThat(respuesta.getStatus()).isEqualTo(400);
        assertThat((String) JsonPath.read(respuesta.getContentAsString(), "$.code")).isEqualTo("ERR_EQUIPMENT_031");
    }

    @Test
    @DisplayName("31 páginas, 400 ERR_EQUIPMENT_032; y las páginas se cuentan recorriéndolas, no por el /Count")
    void paginas() throws Exception {
        for (byte[] demasiadas : List.of(PdfDePrueba.conPaginas(31, "treinta-y-una"),
                PdfDePrueba.conCountFalso(31, 1))) {
            MockHttpServletResponse respuesta = subir(demasiadas);
            assertThat(respuesta.getStatus()).isEqualTo(400);
            assertThat((String) JsonPath.read(respuesta.getContentAsString(), "$.code")).isEqualTo("ERR_EQUIPMENT_032");
        }
        assertThat(subir(PdfDePrueba.conCountFalso(2, 500)).getStatus()).isEqualTo(201);
    }
}

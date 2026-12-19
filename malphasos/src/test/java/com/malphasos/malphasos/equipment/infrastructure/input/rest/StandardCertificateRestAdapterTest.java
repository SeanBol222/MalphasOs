package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import org.springframework.test.web.servlet.ResultActions;

/**
 * Subir y confirmar el certificado de un patrón por HTTP, contra PostgreSQL real (V77), con el lector que no lee: el
 * que hay sin clave y en las pruebas. Los PDF son inventados. Borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StandardCertificateRestAdapterTest {

    private static final String RUTA = "/v1/api/reference-standards";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    private UUID patron;
    private UUID celsius;
    private final List<String> huellas = new ArrayList<>();

    @BeforeEach
    void unPatron() throws Exception {
        String creado = mockMvc.perform(post(RUTA).contentType(MediaType.APPLICATION_JSON).content("""
                        {"nombre": "Termohigrómetro patrón", "serie": "TH-%d", "certificado": "CAL-1",
                         "vencimientoCertificado": "2027-03-31"}
                        """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        patron = UUID.fromString(JsonPath.read(creado, "$.id"));
        celsius = unaUnidad();
    }

    /** Una unidad vigente del catálogo sembrado por V10, que ninguna prueba vacía. */
    private UUID unaUnidad() {
        return jdbc.queryForObject(
                "SELECT k_id_unidad_medida FROM unidad_medida WHERE b_estado_activo ORDER BY n_simbolo_unidad LIMIT 1",
                UUID.class);
    }

    @AfterEach
    void borrarLoInsertado() {
        jdbc.update("DELETE FROM lectura_certificado WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM certificado_anterior_patron WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM incertidumbre_patron WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", patron);
        for (String huella : huellas) {
            jdbc.update("DELETE FROM archivo_certificado WHERE k_huella = ?", huella);
        }
    }

    private ResultActions subir(UUID id, byte[] contenido, String leer) throws Exception {
        huellas.add(CertificateFile.huellaDe(contenido));
        var peticion = multipart(RUTA + "/" + id + "/certificate-readings")
                .file(new MockMultipartFile("archivo", "certificado-ejemplo.pdf", "application/pdf", contenido));
        if (leer != null) {
            peticion.param("leer", leer);
        }
        return mockMvc.perform(peticion);
    }

    private String subida(byte[] contenido) throws Exception {
        return subir(patron, contenido, "false").andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString();
    }

    @Test
    @DisplayName("el servidor sin clave dice que no lee, y los topes de una subida")
    void disponibilidad() throws Exception {
        mockMvc.perform(get(RUTA + "/certificate-reading"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lecturaDisponible").value(false))
                .andExpect(jsonPath("$.maximoBytes").value(20971520))
                .andExpect(jsonPath("$.maximoPaginas").value(30));
    }

    @Test
    @DisplayName("subir sin leer responde 201 SUBIDA, sin propuesta y sin caché (R1, R14)")
    void subirSinLeer() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(3, "subir");

        subir(patron, pdf, "false")
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.estado").value("SUBIDA"))
                .andExpect(jsonPath("$.motivo").isEmpty())
                .andExpect(jsonPath("$.propuesta").isEmpty())
                .andExpect(jsonPath("$.archivo.huella").value(CertificateFile.huellaDe(pdf)))
                .andExpect(jsonPath("$.archivo.nombre").value("certificado-ejemplo.pdf"))
                .andExpect(jsonPath("$.archivo.paginas").value(3))
                .andExpect(jsonPath("$.archivo.tamanoBytes").value(pdf.length));
    }

    @Test
    @DisplayName("leer, que es lo que se pide si no se dice, sin clave responde 409 ERR_EQUIPMENT_034 y no guarda nada (R1)")
    void leerSinClave() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(1, "sin-clave");

        subir(patron, pdf, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_034"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM archivo_certificado WHERE k_huella = ?", Integer.class,
                CertificateFile.huellaDe(pdf))).isZero();
    }

    @Test
    @DisplayName("el mismo PDF dos veces es un archivo y dos lecturas (R4)")
    void elMismoDosVeces() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(2, "dos-veces");

        String primera = subida(pdf);
        String segunda = subida(pdf);

        assertThat((String) JsonPath.read(primera, "$.id")).isNotEqualTo(JsonPath.read(segunda, "$.id"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM archivo_certificado WHERE k_huella = ?", Integer.class,
                CertificateFile.huellaDe(pdf))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lectura_certificado WHERE k_id_equipo_patron = ?",
                Integer.class, patron)).isEqualTo(2);
    }

    @Test
    @DisplayName("lo que no es un PDF responde 400 ERR_EQUIPMENT_031, aunque el navegador diga que lo es (R2)")
    void noEsUnPdf() throws Exception {
        subir(patron, "<html>no</html>".getBytes(StandardCharsets.UTF_8), "false")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_031"));
        subir(patron, PdfDePrueba.cifradoConContrasena(), "false")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_031"));
        subir(patron, new byte[0], "false")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_031"));
    }

    @Test
    @DisplayName("un PDF con restricciones del dueño, que abre sin contraseña, se guarda tal como llegó")
    void conRestriccionesDelDueno() throws Exception {
        byte[] pdf = PdfDePrueba.cifradoSinContrasenaDeApertura();

        subir(patron, pdf, "false")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.archivo.huella").value(CertificateFile.huellaDe(pdf)))
                .andExpect(jsonPath("$.archivo.paginas").value(1));
        assertThat(jdbc.queryForObject("SELECT b_contenido FROM archivo_certificado WHERE k_huella = ?", byte[].class,
                CertificateFile.huellaDe(pdf))).isEqualTo(pdf);
    }

    @Test
    @DisplayName("más de 30 páginas responde 400 ERR_EQUIPMENT_032 (R2)")
    void demasiadasPaginas() throws Exception {
        subir(patron, PdfDePrueba.conPaginas(31, "largo"), "false")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_032"));
    }

    @Test
    @DisplayName("más de 20 MB responde 413 ERR_EQUIPMENT_033 (R2)")
    void demasiadoGrande() throws Exception {
        byte[] grande = new byte[CertificateFile.MAXIMO_BYTES + 1];
        System.arraycopy("%PDF-1.7".getBytes(StandardCharsets.US_ASCII), 0, grande, 0, 8);

        subir(patron, grande, "false")
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_033"));
    }

    @Test
    @DisplayName("un patrón que no existe responde 404 ERR_EQUIPMENT_017; uno retirado, 409 ERR_EQUIPMENT_030")
    void patronQueNoRecibe() throws Exception {
        subir(UUID.randomUUID(), PdfDePrueba.conPaginas(1, "nadie"), "false")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_017"));

        mockMvc.perform(delete(RUTA + "/" + patron)).andExpect(status().isNoContent());
        subir(patron, PdfDePrueba.conPaginas(1, "retirado"), "false")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_030"));
    }

    private String confirmar(String idLectura, String certificado, String incertidumbres) {
        return """
                {"idLectura": "%s", "certificado": "%s", "empresaCalibradora": "Laboratorio de ejemplo",
                 "fechaCalibracion": "2026-11-12", "vencimientoCertificado": "2027-11-12", "rango": "10 a 50 °C",
                 "resolucion": "0,1 °C", "incertidumbres": %s, "serieConfirmada": false}
                """.formatted(idLectura, certificado, incertidumbres);
    }

    @Test
    @DisplayName("confirmar con otro número renueva: el anterior sale con su número y el PDF nuevo queda (R9, R14)")
    void confirmarRenueva() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(2, "renovar");
        String lectura = JsonPath.read(subida(pdf), "$.id");
        String incertidumbres =
                "[{\"idUnidad\": \"" + celsius + "\", \"incertidumbre\": 0.3, \"factorCobertura\": 2}]";

        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar(lectura, "CAL-2", incertidumbres)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.certificado").value("CAL-2"))
                .andExpect(jsonPath("$.vencimientoCertificado").value("2027-11-12"))
                .andExpect(jsonPath("$.empresaCalibradora").value("Laboratorio de ejemplo"))
                .andExpect(jsonPath("$.certificadoPdf.huella").value(CertificateFile.huellaDe(pdf)))
                .andExpect(jsonPath("$.certificadoPdf.paginas").value(2))
                .andExpect(jsonPath("$.certificadosAnteriores", hasSize(1)))
                .andExpect(jsonPath("$.certificadosAnteriores[0].certificado").value("CAL-1"))
                .andExpect(jsonPath("$.certificadosAnteriores[0].pdf").isEmpty())
                .andExpect(jsonPath("$.incertidumbres", hasSize(1)))
                .andExpect(jsonPath("$.incertidumbres[0].incertidumbre").value(0.3));

        assertThat(jdbc.queryForObject("SELECT n_estado FROM lectura_certificado WHERE k_id_lectura = ?::uuid",
                String.class, lectura)).isEqualTo("CONFIRMADA");
        assertThat(jdbc.queryForObject("SELECT t_confirmado ->> 'certificado' FROM lectura_certificado"
                + " WHERE k_id_lectura = ?::uuid", String.class, lectura)).isEqualTo("CAL-2");
    }

    @Test
    @DisplayName("confirmar con el mismo número completa, sin anterior; confirmar otra vez responde 409 ERR_EQUIPMENT_037")
    void confirmarCompletaYUnaVez() throws Exception {
        String lectura = JsonPath.read(subida(PdfDePrueba.conPaginas(1, "completar")), "$.id");

        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar(lectura, " CAL-1 ", "[]")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificado").value("CAL-1"))
                .andExpect(jsonPath("$.certificadosAnteriores", hasSize(0)))
                .andExpect(jsonPath("$.certificadoPdf.huella").isNotEmpty());

        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar(lectura, "CAL-1", "[]")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_037"));
    }

    @Test
    @DisplayName("una lectura que no existe o es de otro patrón responde 404 ERR_EQUIPMENT_036 (R7)")
    void lecturaQueNoEsSuya() throws Exception {
        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar(UUID.randomUUID().toString(), "CAL-2", "[]")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_036"));
    }

    @Test
    @DisplayName("una unidad que no existe responde 404 ERR_EQUIPMENT_012; una U de cero, 400 ERR_EQUIPMENT_007")
    void incertidumbresQueNoSirven() throws Exception {
        String lectura = JsonPath.read(subida(PdfDePrueba.conPaginas(1, "unidades")), "$.id");

        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar(lectura, "CAL-2", "[{\"idUnidad\": \"" + UUID.randomUUID()
                                + "\", \"incertidumbre\": 0.3, \"factorCobertura\": 2}]")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_012"));

        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar(lectura, "CAL-2", "[{\"idUnidad\": \"" + celsius
                                + "\", \"incertidumbre\": 0, \"factorCobertura\": 2}]")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_007"));
    }

    @Test
    @DisplayName("una calibración posterior al vencimiento es un dato inválido, 400 ERR_EQUIPMENT_007")
    void calibracionPosterior() throws Exception {
        String lectura = JsonPath.read(subida(PdfDePrueba.conPaginas(1, "fechas")), "$.id");

        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar(lectura, "CAL-2", "[]").replace("2026-11-12", "2028-01-01")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_007"));
    }

    @Test
    @DisplayName("el PDF de una lectura suya se sirve en línea, sin caché ni adivinar el tipo (R11)")
    void elPdfDeUnaLectura() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(1, "servir");
        subida(pdf);

        mockMvc.perform(get(RUTA + "/" + patron + "/certificates/" + CertificateFile.huellaDe(pdf)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(content().bytes(pdf))
                .andExpect(header().string("Content-Disposition", "inline; filename=\"certificado-ejemplo.pdf\""))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", "private, no-store"));
    }

    @Test
    @DisplayName("el PDF vigente y el de un certificado anterior se sirven por su patrón (R11)")
    void elVigenteYElAnterior() throws Exception {
        byte[] primero = PdfDePrueba.conPaginas(1, "primero");
        byte[] segundo = PdfDePrueba.conPaginas(1, "segundo");
        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar(JsonPath.read(subida(primero), "$.id"), "CAL-1", "[]")))
                .andExpect(status().isOk());
        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar(JsonPath.read(subida(segundo), "$.id"), "CAL-2", "[]")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificadosAnteriores[0].pdf.huella").value(CertificateFile.huellaDe(primero)));
        // Las lecturas no cuentan: así se ve que el anterior se sirve por serlo.
        jdbc.update("DELETE FROM lectura_certificado WHERE k_id_equipo_patron = ?", patron);

        mockMvc.perform(get(RUTA + "/" + patron + "/certificates/" + CertificateFile.huellaDe(primero)))
                .andExpect(status().isOk()).andExpect(content().bytes(primero));
        mockMvc.perform(get(RUTA + "/" + patron + "/certificates/" + CertificateFile.huellaDe(segundo)))
                .andExpect(status().isOk()).andExpect(content().bytes(segundo));
    }

    @Test
    @DisplayName("el PDF de otro patrón no se sirve por este: 404 ERR_EQUIPMENT_039 (R11)")
    void elDeOtroPatron() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(1, "ajeno");
        subida(pdf);
        String otro = JsonPath.read(mockMvc.perform(post(RUTA).contentType(MediaType.APPLICATION_JSON).content("""
                        {"nombre": "Otro", "serie": "OT-%d", "certificado": "C-9", "vencimientoCertificado": "2027-01-31"}
                        """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        try {
            mockMvc.perform(get(RUTA + "/" + otro + "/certificates/" + CertificateFile.huellaDe(pdf)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_039"));
        } finally {
            jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?::uuid", otro);
        }
    }

    @Test
    @DisplayName("una huella con forma inválida es un dato inválido, 400 ERR_EQUIPMENT_007; un patrón que no existe, 404")
    void huellaInvalida() throws Exception {
        mockMvc.perform(get(RUTA + "/" + patron + "/certificates/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_007"));
        mockMvc.perform(get(RUTA + "/" + patron + "/certificates/" + "A".repeat(64)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_007"));
        mockMvc.perform(get(RUTA + "/" + UUID.randomUUID() + "/certificates/" + "a".repeat(64)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_017"));
    }
}

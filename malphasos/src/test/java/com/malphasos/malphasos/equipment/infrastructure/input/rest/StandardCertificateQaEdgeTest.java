package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.input.StandardCertificateServicePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.ConfirmCertificateCommand;
import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.exception.CertificateReadingAlreadyConfirmedException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
 * Casos límite de subir y confirmar el certificado de un patrón (QA, V77), por HTTP contra PostgreSQL real, con el
 * lector que no lee. Todos los PDF y los datos son inventados. Borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StandardCertificateQaEdgeTest {

    private static final String RUTA = "/v1/api/reference-standards";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StandardCertificateServicePort servicio;

    private final List<UUID> patrones = new ArrayList<>();
    private final List<String> huellas = new ArrayList<>();

    private UUID patron;

    @BeforeEach
    void unPatron() throws Exception {
        patron = nuevoPatron();
    }

    private UUID nuevoPatron() throws Exception {
        String creado = mockMvc.perform(post(RUTA).contentType(MediaType.APPLICATION_JSON).content("""
                        {"nombre": "Patrón de ejemplo QA", "serie": "QA-%d", "certificado": "CAL-1",
                         "vencimientoCertificado": "2027-03-31"}
                        """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(creado, "$.id"));
        patrones.add(id);
        return id;
    }

    @AfterEach
    void borrarLoInsertado() {
        for (UUID id : patrones) {
            jdbc.update("DELETE FROM lectura_certificado WHERE k_id_equipo_patron = ?", id);
            jdbc.update("DELETE FROM certificado_anterior_patron WHERE k_id_equipo_patron = ?", id);
            jdbc.update("DELETE FROM incertidumbre_patron WHERE k_id_equipo_patron = ?", id);
            jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", id);
        }
        for (String huella : huellas) {
            jdbc.update("DELETE FROM archivo_certificado WHERE k_huella = ?", huella);
        }
    }

    private ResultActions subir(UUID id, byte[] contenido, String nombre) throws Exception {
        huellas.add(CertificateFile.huellaDe(contenido));
        return mockMvc.perform(multipart(RUTA + "/" + id + "/certificate-readings")
                .file(new MockMultipartFile("archivo", nombre, "application/pdf", contenido))
                .param("leer", "false"));
    }

    private String lectura(UUID id, byte[] contenido) throws Exception {
        return JsonPath.read(subir(id, contenido, "certificado-ejemplo.pdf").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private int archivos(byte[] contenido) {
        return jdbc.queryForObject("SELECT count(*) FROM archivo_certificado WHERE k_huella = ?", Integer.class,
                CertificateFile.huellaDe(contenido));
    }

    private static String confirmar(String idLectura, String certificado, boolean serieConfirmada) {
        return """
                {"idLectura": "%s", "certificado": "%s", "empresaCalibradora": "Laboratorio de ejemplo",
                 "fechaCalibracion": "2026-11-12", "vencimientoCertificado": "2027-11-12", "rango": null,
                 "resolucion": null, "incertidumbres": [], "serieConfirmada": %s}
                """.formatted(idLectura, certificado, serieConfirmada);
    }

    // --- R2: el archivo -----------------------------------------------------------------------------------

    @Test
    @DisplayName("un archivo de 0 bytes responde 400 ERR_EQUIPMENT_031 y no guarda nada")
    void vacio() throws Exception {
        subir(patron, new byte[0], "vacio.pdf")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_031"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lectura_certificado WHERE k_id_equipo_patron = ?",
                Integer.class, patron)).isZero();
    }

    @Test
    @DisplayName("un texto que empieza como un PDF pero no lo es responde 400 ERR_EQUIPMENT_031 y no guarda nada")
    void cabeceraSinPdf() throws Exception {
        byte[] falso = "%PDF-1.7\nesto no es un PDF de verdad\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

        subir(patron, falso, "falso.pdf")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_031"));
        assertThat(archivos(falso)).isZero();
    }

    @Test
    @DisplayName("un PDF de verdad precedido de un byte no empieza por %PDF- y responde 400 ERR_EQUIPMENT_031")
    void pdfConUnByteDelante() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(1, "desplazado");
        byte[] desplazado = new byte[pdf.length + 1];
        desplazado[0] = ' ';
        System.arraycopy(pdf, 0, desplazado, 1, pdf.length);

        subir(patron, desplazado, "desplazado.pdf")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_031"));
        assertThat(archivos(desplazado)).isZero();
    }

    @Test
    @DisplayName("un PDF que pide contraseña para abrirse responde 400 ERR_EQUIPMENT_031 y no guarda nada")
    void cifrado() throws Exception {
        byte[] cifrado = PdfDePrueba.cifradoConContrasena();

        subir(patron, cifrado, "cifrado.pdf")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_031"));
        assertThat(archivos(cifrado)).isZero();
    }

    @Test
    @DisplayName("30 páginas se aceptan; 31 responden 400 ERR_EQUIPMENT_032 y no guardan nada")
    void elTopeDePaginas() throws Exception {
        byte[] treinta = PdfDePrueba.conPaginas(30, "treinta");
        byte[] treintaYUna = PdfDePrueba.conPaginas(31, "treinta-y-una");

        subir(patron, treinta, "treinta.pdf")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.archivo.paginas").value(30));
        subir(patron, treintaYUna, "treinta-y-una.pdf")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_032"));
        assertThat(archivos(treintaYUna)).isZero();
    }

    // --- R3: el nombre --------------------------------------------------------------------------------------

    @ParameterizedTest(name = "«{0}» se guarda como «{1}»")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "../../../etc/passwd.pdf|passwd.pdf",
        "C:\\Users\\ejemplo\\Escritorio\\cert.pdf|cert.pdf",
        "/var/tmp/cert.pdf|cert.pdf",
        "`cert\"x\".pdf`|certx.pdf",
        "...oculto.pdf|oculto.pdf",
        "`   `|certificado.pdf",
        "/|certificado.pdf",
        "..|certificado.pdf",
        "Certificado año ñ.pdf|Certificado año ñ.pdf",
    })
    @DisplayName("el nombre se sanea: sin ruta, sin comillas ni barras, sin puntos delante")
    void elNombreSeSanea(String original, String guardado) throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(1, "nombre-" + original);

        subir(patron, pdf, original)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.archivo.nombre").value(guardado));
        assertThat(jdbc.queryForObject("SELECT n_nombre_archivo FROM archivo_certificado WHERE k_huella = ?",
                String.class, CertificateFile.huellaDe(pdf))).isEqualTo(guardado);
    }

    @Test
    @DisplayName("los caracteres de control y de formato se quitan, también el que invierte el texto")
    void caracteresDeControl() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(1, "control");

        subir(patron, pdf, "cert\u0000ifi\r\ncado\u202Efdp.exe\u200B.pdf")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.archivo.nombre").value("certificadofdp.exe.pdf"));
    }

    @Test
    @DisplayName("un nombre de 250 caracteres sin espacios se corta en 200, y la descarga lo nombra entre comillas")
    void nombreLargo() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(1, "largo");
        String largo = "a".repeat(246) + ".pdf";

        subir(patron, pdf, largo)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.archivo.nombre").value("a".repeat(200)));
        mockMvc.perform(get(RUTA + "/" + patron + "/certificates/" + CertificateFile.huellaDe(pdf)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "inline; filename=\"" + "a".repeat(200) + "\""));
    }

    @Test
    @DisplayName("un nombre con letras fuera de ASCII va codificado en la descarga (RFC 6266), sin romper la cabecera")
    void nombreConTildes() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(1, "tildes");
        subir(patron, pdf, "Certificado año ñ.pdf").andExpect(status().isCreated());

        String disposicion = mockMvc.perform(get(RUTA + "/" + patron + "/certificates/"
                        + CertificateFile.huellaDe(pdf)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getHeader("Content-Disposition");
        assertThat(disposicion).startsWith("inline; ").contains("filename*=UTF-8''Certificado%20a%C3%B1o%20%C3%B1.pdf")
                .doesNotContain("\r").doesNotContain("\n");
    }

    // --- R4 y R11: el mismo PDF en dos patrones -------------------------------------------------------------

    @Test
    @DisplayName("el mismo PDF en dos patrones es un archivo; cada uno lo sirve por su lectura, y uno tercero no")
    void elMismoPdfEnDosPatrones() throws Exception {
        UUID otro = nuevoPatron();
        UUID tercero = nuevoPatron();
        byte[] pdf = PdfDePrueba.conPaginas(1, "compartido");
        String huella = CertificateFile.huellaDe(pdf);

        lectura(patron, pdf);
        lectura(otro, pdf);

        assertThat(archivos(pdf)).isEqualTo(1);
        mockMvc.perform(get(RUTA + "/" + patron + "/certificates/" + huella)).andExpect(status().isOk())
                .andExpect(content().bytes(pdf));
        mockMvc.perform(get(RUTA + "/" + otro + "/certificates/" + huella)).andExpect(status().isOk());
        mockMvc.perform(get(RUTA + "/" + tercero + "/certificates/" + huella))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_039"));
        mockMvc.perform(get(RUTA + "/" + patron + "/certificates/" + huella.toUpperCase()))
                .andExpect(status().isBadRequest());
    }

    // --- R8: la serie -----------------------------------------------------------------------------------------

    @Test
    @DisplayName("una lectura SUBIDA no tiene serie leída: se confirma sin serieConfirmada (R8)")
    void subidaSinSerie() throws Exception {
        String id = lectura(patron, PdfDePrueba.conPaginas(1, "sin-serie"));

        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar(id, "CAL-1", false)))
                .andExpect(status().isOk());
    }

    // --- R9: completar, renovar y el PATCH -------------------------------------------------------------------

    @Test
    @DisplayName("renovar dos veces deja dos anteriores, el más reciente primero, cada uno con su PDF")
    void dosRenovaciones() throws Exception {
        byte[] primero = PdfDePrueba.conPaginas(1, "renovacion-1");
        byte[] segundo = PdfDePrueba.conPaginas(1, "renovacion-2");
        byte[] tercero = PdfDePrueba.conPaginas(1, "renovacion-3");

        confirmarOk(lectura(patron, primero), "CAL-1");
        confirmarOk(lectura(patron, segundo), "CAL-2");
        confirmarOk(lectura(patron, tercero), "CAL-3")
                .andExpect(jsonPath("$.certificado").value("CAL-3"))
                .andExpect(jsonPath("$.certificadoPdf.huella").value(CertificateFile.huellaDe(tercero)))
                .andExpect(jsonPath("$.certificadosAnteriores.length()").value(2))
                .andExpect(jsonPath("$.certificadosAnteriores[0].certificado").value("CAL-2"))
                .andExpect(jsonPath("$.certificadosAnteriores[0].pdf.huella").value(CertificateFile.huellaDe(segundo)))
                .andExpect(jsonPath("$.certificadosAnteriores[1].certificado").value("CAL-1"))
                .andExpect(jsonPath("$.certificadosAnteriores[1].pdf.huella").value(CertificateFile.huellaDe(primero)));
    }

    private ResultActions confirmarOk(String idLectura, String certificado) throws Exception {
        return mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar(idLectura, certificado, false)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("con el PATCH, cambiar el número archiva el vigente con su PDF y deja el patrón sin PDF; "
            + "no cambiarlo conserva el PDF (R9)")
    void elPatchArchiva() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(1, "patch");
        confirmarOk(lectura(patron, pdf), "CAL-1");

        mockMvc.perform(patch(RUTA + "/" + patron).contentType(MediaType.APPLICATION_JSON).content("""
                        {"nombre": "Patrón de ejemplo QA renombrado", "serie": "%s", "certificado": "CAL-1",
                         "vencimientoCertificado": "2027-11-12"}
                        """.formatted(serie())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificadoPdf.huella").value(CertificateFile.huellaDe(pdf)))
                .andExpect(jsonPath("$.certificadosAnteriores.length()").value(0));

        mockMvc.perform(patch(RUTA + "/" + patron).contentType(MediaType.APPLICATION_JSON).content("""
                        {"nombre": "Patrón de ejemplo QA renombrado", "serie": "%s", "certificado": "CAL-9",
                         "vencimientoCertificado": "2028-01-31"}
                        """.formatted(serie())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificadoPdf").isEmpty())
                .andExpect(jsonPath("$.certificadosAnteriores.length()").value(1))
                .andExpect(jsonPath("$.certificadosAnteriores[0].certificado").value("CAL-1"))
                .andExpect(jsonPath("$.certificadosAnteriores[0].pdf.huella").value(CertificateFile.huellaDe(pdf)));
        assertThat(jdbc.queryForObject("SELECT k_huella_certificado FROM equipo_patron WHERE k_id_equipo_patron = ?",
                String.class, patron)).isNull();
        // El PDF del anterior se sigue sirviendo por su patrón.
        mockMvc.perform(get(RUTA + "/" + patron + "/certificates/" + CertificateFile.huellaDe(pdf)))
                .andExpect(status().isOk());
    }

    private String serie() {
        return jdbc.queryForObject("SELECT k_serie FROM equipo_patron WHERE k_id_equipo_patron = ?", String.class,
                patron);
    }

    // --- R10: retirado ------------------------------------------------------------------------------------------

    @Test
    @DisplayName("un patrón retirado tras subir no confirma: 409 ERR_EQUIPMENT_030, y la lectura sigue sin confirmar")
    void retiradoNoConfirma() throws Exception {
        String id = lectura(patron, PdfDePrueba.conPaginas(1, "retirado"));
        mockMvc.perform(delete(RUTA + "/" + patron)).andExpect(status().isNoContent());

        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar(id, "CAL-2", false)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_030"));
        assertThat(jdbc.queryForObject("SELECT n_estado FROM lectura_certificado WHERE k_id_lectura = ?::uuid",
                String.class, id)).isEqualTo("SUBIDA");
        assertThat(jdbc.queryForObject("SELECT n_certificado FROM equipo_patron WHERE k_id_equipo_patron = ?",
                String.class, patron)).isEqualTo("CAL-1");
    }

    // --- R7: dos confirmaciones a la vez --------------------------------------------------------------------

    @Test
    @DisplayName("dos confirmaciones a la vez de la misma lectura: una gana y la otra ve la lectura confirmada (R7)")
    void dosConfirmacionesALaVez() throws Exception {
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < 8; i++) {
                final int vuelta = i;
                UUID id = UUID.fromString(lectura(patron, PdfDePrueba.conPaginas(1, "a-la-vez-" + vuelta)));
                CountDownLatch salida = new CountDownLatch(1);
                Callable<String> confirmar = () -> {
                    salida.await();
                    try {
                        servicio.confirm(new ConfirmCertificateCommand(patron, id, "CAL-" + (10 + vuelta), null,
                                null, LocalDate.of(2028, 1, 31), null, null, List.of(), false, null));
                        return "ok";
                    } catch (CertificateReadingAlreadyConfirmedException repetida) {
                        return "409";
                    }
                };
                Future<String> uno = hilos.submit(confirmar);
                Future<String> dos = hilos.submit(confirmar);
                salida.countDown();

                assertThat(List.of(uno.get(), dos.get())).containsExactlyInAnyOrder("ok", "409");
                assertThat(jdbc.queryForObject("SELECT count(*) FROM certificado_anterior_patron"
                        + " WHERE k_id_equipo_patron = ?", Integer.class, patron)).isEqualTo(vuelta + 1);
            }
        } finally {
            hilos.shutdownNow();
        }
    }
}

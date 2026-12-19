package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReaderException;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateReaderPort;
import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Confidence;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Field;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingFailure;
import com.malphasos.malphasos.equipment.domain.referenceStandard.UnitOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * La lectura con IA de extremo a extremo por HTTP, contra PostgreSQL real (V77), con el lector sustituido por un doble:
 * ninguna prueba llama a la API real. El tope por hora es de dos para poder llenarlo. Borra lo que inserta.
 */
@SpringBootTest(properties = "app.certificate-reading.max-per-hour=2")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StandardCertificateReadingIntegrationTest {

    private static final String RUTA = "/v1/api/reference-standards";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private CertificateReaderPort lector;

    private UUID patron;
    private String simbolo;
    private UUID unidad;
    private final List<String> huellas = new ArrayList<>();

    @BeforeEach
    void unPatronYUnLectorConClave() throws Exception {
        String creado = mockMvc.perform(post(RUTA).contentType(MediaType.APPLICATION_JSON).content("""
                        {"nombre": "Termohigrómetro patrón", "serie": "TH-%d", "certificado": "CAL-1",
                         "vencimientoCertificado": "2027-03-31"}
                        """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        patron = UUID.fromString(JsonPath.read(creado, "$.id"));
        // El «%» de la humedad relativa, que V10 siembra junto a otro «%», el de concentración.
        unidad = jdbc.queryForObject("SELECT u.k_id_unidad_medida FROM unidad_medida u JOIN magnitud m USING"
                + " (k_id_magnitud) WHERE m.n_codigo_magnitud = 'humedad_relativa' AND u.n_simbolo_unidad = '%'",
                UUID.class);
        simbolo = "% (" + jdbc.queryForObject("SELECT n_nombre_magnitud FROM magnitud WHERE n_codigo_magnitud ="
                + " 'humedad_relativa'", String.class) + ")";
        when(lector.available()).thenReturn(true);
        when(lector.model()).thenReturn("modelo-de-prueba");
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

    private ResultActions subir(byte[] pdf) throws Exception {
        huellas.add(CertificateFile.huellaDe(pdf));
        return mockMvc.perform(multipart(RUTA + "/" + patron + "/certificate-readings")
                .file(new MockMultipartFile("archivo", "certificado.pdf", "application/pdf", pdf)));
    }

    private CertificateExtraction leido() {
        return new CertificateExtraction(true, new Field("OTRA-SERIE", 1, Confidence.ALTA),
                new Field("LE-2026-0412", 1, Confidence.ALTA), new Field("Laboratorio de ejemplo", 1, Confidence.ALTA),
                new Field("2026-11-12", 1, Confidence.ALTA), new Field("10 a 50", 1, Confidence.ALTA),
                new Field("0,1", 1, Confidence.BAJA),
                List.of(new CertificateExtraction.Point(simbolo, "%HR", "40", "0.30", "2", false, 1, Confidence.ALTA)),
                1200, 300);
    }

    @Test
    @DisplayName("con lector, el servidor dice que lee")
    void disponible() throws Exception {
        mockMvc.perform(get(RUTA + "/certificate-reading")).andExpect(jsonPath("$.lecturaDisponible").value(true));
    }

    @Test
    @DisplayName("subir y leer responde 201 PROPUESTA con la forma del contrato; confirmar sin comparar la serie, 409")
    void propuestaYSerie() throws Exception {
        when(lector.read(any(), any())).thenReturn(leido());

        String respuesta = subir(PdfDePrueba.conPaginas(1, "leer-" + UUID.randomUUID()))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.estado").value("PROPUESTA"))
                .andExpect(jsonPath("$.motivo").isEmpty())
                .andExpect(jsonPath("$.propuesta.serie.valor").value("OTRA-SERIE"))
                .andExpect(jsonPath("$.propuesta.serie.coincide").value(false))
                .andExpect(jsonPath("$.propuesta.certificado.valor").value("LE-2026-0412"))
                .andExpect(jsonPath("$.propuesta.certificado.pagina").value(1))
                .andExpect(jsonPath("$.propuesta.certificado.dudoso").value(false))
                .andExpect(jsonPath("$.propuesta.fechaCalibracion.valor").value("2026-11-12"))
                .andExpect(jsonPath("$.propuesta.resolucion.dudoso").value(true))
                .andExpect(jsonPath("$.propuesta.incertidumbres[0].idUnidad").value(unidad.toString()))
                .andExpect(jsonPath("$.propuesta.incertidumbres[0].incertidumbre").value(0.30))
                .andExpect(jsonPath("$.propuesta.incertidumbres[0].factorCobertura").value(2))
                .andExpect(jsonPath("$.propuesta.incertidumbres[0].puntosLeidos").value(1))
                .andReturn().getResponse().getContentAsString();

        assertThat(jdbc.queryForObject("SELECT t_propuesta -> 'certificado' ->> 'valor' FROM lectura_certificado"
                + " WHERE k_id_lectura = ?::uuid", String.class, (String) JsonPath.read(respuesta, "$.id")))
                .isEqualTo("LE-2026-0412");

        String confirmar = """
                {"idLectura": "%s", "certificado": "LE-2026-0412", "vencimientoCertificado": "2027-11-12",
                 "incertidumbres": [], "serieConfirmada": %s}
                """;
        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar.formatted(JsonPath.read(respuesta, "$.id"), "false")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_038"));
        mockMvc.perform(post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON)
                        .content(confirmar.formatted(JsonPath.read(respuesta, "$.id"), "true")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificado").value("LE-2026-0412"))
                .andExpect(jsonPath("$.certificadoPdf.huella").isNotEmpty());
    }

    @Test
    @DisplayName("uno con restricciones del dueño llega al lector como la copia sin ellas que hizo el proceso aparte")
    void conRestriccionesSeLeeLaCopia() throws Exception {
        when(lector.read(any(), any())).thenReturn(leido());
        byte[] original = PdfDePrueba.cifradoSinContrasenaDeApertura();

        subir(original).andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("PROPUESTA"));

        ArgumentCaptor<byte[]> leidoPorLaIa = ArgumentCaptor.forClass(byte[].class);
        verify(lector).read(leidoPorLaIa.capture(), any());
        assertThat(leidoPorLaIa.getValue()).isNotEqualTo(original);
        try (PDDocument copia = Loader.loadPDF(leidoPorLaIa.getValue())) {
            assertThat(copia.isEncrypted()).isFalse();
            assertThat(copia.getNumberOfPages()).isEqualTo(1);
        }
        // Lo que se guarda es el original, con su huella.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM archivo_certificado WHERE k_huella = ?", Integer.class,
                CertificateFile.huellaDe(original))).isOne();
    }

    @Test
    @DisplayName("si la IA no puede, 201 FALLIDA con su motivo y el archivo guardado (D11)")
    void fallida() throws Exception {
        when(lector.read(any(), any())).thenThrow(new CertificateReaderException(
                CertificateReadingFailure.SERVICIO_NO_RESPONDE, "no", null, null));

        subir(PdfDePrueba.conPaginas(1, "falla-" + UUID.randomUUID()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("FALLIDA"))
                .andExpect(jsonPath("$.motivo").value("SERVICIO_NO_RESPONDE"))
                .andExpect(jsonPath("$.propuesta").isEmpty())
                .andExpect(jsonPath("$.archivo.huella").isNotEmpty());
    }

    @Test
    @DisplayName("lleno el tope de la hora, 429 ERR_EQUIPMENT_035 con Retry-After, y sin leer (R13)")
    void tope() throws Exception {
        when(lector.read(any(), any())).thenReturn(leido());
        subir(PdfDePrueba.conPaginas(1, "uno-" + UUID.randomUUID())).andExpect(status().isCreated());
        subir(PdfDePrueba.conPaginas(1, "dos-" + UUID.randomUUID())).andExpect(status().isCreated());

        String retryAfter = subir(PdfDePrueba.conPaginas(1, "tres-" + UUID.randomUUID()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_035"))
                .andReturn().getResponse().getHeader("Retry-After");

        assertThat(Long.parseLong(retryAfter)).isBetween(1L, 3600L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lectura_certificado WHERE k_id_equipo_patron = ?",
                Integer.class, patron)).isEqualTo(2);
        // Subir sin leer no cuenta para el tope.
        byte[] sinLeer = PdfDePrueba.conPaginas(1, "sin-leer-" + UUID.randomUUID());
        huellas.add(CertificateFile.huellaDe(sinLeer));
        mockMvc.perform(multipart(RUTA + "/" + patron + "/certificate-readings")
                        .file(new MockMultipartFile("archivo", "c.pdf", "application/pdf", sinLeer))
                        .param("leer", "false"))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("con el catálogo como lo siembra V10, cada unidad va con su magnitud y «%» solo no se adivina")
    void elPorCientoDeDosMagnitudes() throws Exception {
        CertificateExtraction conDosPorCiento = new CertificateExtraction(true, new Field("X", 1, Confidence.ALTA),
                new Field("LE-1", 1, Confidence.ALTA), Field.VACIO, Field.VACIO, Field.VACIO, Field.VACIO,
                List.of(new CertificateExtraction.Point("%", "%", "50 %", "1.5", "2", false, 1, Confidence.ALTA),
                        new CertificateExtraction.Point(simbolo, "%HR", "60 %HR", "2.0", "2", false, 1,
                                Confidence.ALTA)),
                10, 10);
        when(lector.read(any(), any())).thenReturn(conDosPorCiento);

        subir(PdfDePrueba.conPaginas(1, "por-ciento-" + UUID.randomUUID()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.propuesta.incertidumbres[0].idUnidad").isEmpty())
                .andExpect(jsonPath("$.propuesta.incertidumbres[0].dudoso").value(true))
                .andExpect(jsonPath("$.propuesta.incertidumbres[1].idUnidad").value(unidad.toString()))
                .andExpect(jsonPath("$.propuesta.incertidumbres[1].dudoso").value(false));

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<UnitOption>> ofrecidas = org.mockito.ArgumentCaptor.forClass(List.class);
        org.mockito.Mockito.verify(lector).read(any(), ofrecidas.capture());
        List<String> etiquetas = ofrecidas.getValue().stream().map(UnitOption::etiqueta).toList();
        assertThat(etiquetas).doesNotHaveDuplicates().contains(simbolo);
        assertThat(etiquetas).filteredOn(e -> e.startsWith("% (")).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("un PDF con restricciones del dueño se le da a la IA sin ellas, y se guarda el original")
    void conRestriccionesDelDueno() throws Exception {
        when(lector.read(any(), any())).thenReturn(leido());
        byte[] pdf = PdfDePrueba.cifradoSinContrasenaDeApertura();

        subir(pdf).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("PROPUESTA"))
                .andExpect(jsonPath("$.archivo.huella").value(CertificateFile.huellaDe(pdf)));

        org.mockito.ArgumentCaptor<byte[]> leido = org.mockito.ArgumentCaptor.forClass(byte[].class);
        org.mockito.Mockito.verify(lector).read(leido.capture(), any());
        try (var documento = org.apache.pdfbox.Loader.loadPDF(leido.getValue())) {
            assertThat(documento.isEncrypted()).isFalse();
        }
        assertThat(jdbc.queryForObject("SELECT b_contenido FROM archivo_certificado WHERE k_huella = ?", byte[].class,
                CertificateFile.huellaDe(pdf))).isEqualTo(pdf);
    }

    private UUID unidadDe(String magnitud, String simbolo) {
        return jdbc.queryForObject("SELECT u.k_id_unidad_medida FROM unidad_medida u JOIN magnitud m USING"
                + " (k_id_magnitud) WHERE m.n_codigo_magnitud = ? AND u.n_simbolo_unidad = ?", UUID.class, magnitud,
                simbolo);
    }

    @Test
    @DisplayName("«83 mg» de un patrón que se usa en g y en kg: dos filas, 0.083 g y 0.000083 kg (V78)")
    void convertidaALasUnidadesEnUso() throws Exception {
        UUID tipo = UUID.randomUUID();
        UUID enGramos = UUID.randomUUID();
        UUID enKilos = UUID.randomUUID();
        jdbc.update("INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,"
                + " t_recomendaciones_cuidado, t_tecnologia_predominante) VALUES (?, ?, 'D', 'C', 'T')", tipo,
                "Balanza " + System.nanoTime());
        for (UUID[] verificacion : new UUID[][] {{enGramos, unidadDe("masa", "g")}, {enKilos, unidadDe("masa", "kg")}}) {
            jdbc.update("INSERT INTO verificacion_tipo_equipo (k_id_verificacion, k_id_tipo_equipo, k_id_unidad_medida,"
                    + " n_modalidad_verificacion) VALUES (?, ?, ?, 'patron_equipo_variable')", verificacion[0], tipo,
                    verificacion[1]);
            jdbc.update("INSERT INTO patron_verificacion (k_id_verificacion, k_id_equipo_patron) VALUES (?, ?)",
                    verificacion[0], patron);
        }
        String miligramos = "mg (" + jdbc.queryForObject("SELECT n_nombre_magnitud FROM magnitud WHERE"
                + " n_codigo_magnitud = 'masa'", String.class) + ")";
        when(lector.read(any(), any())).thenReturn(new CertificateExtraction(true,
                new Field("X", 1, Confidence.ALTA), new Field("LE-1", 1, Confidence.ALTA), Field.VACIO, Field.VACIO,
                Field.VACIO, Field.VACIO,
                List.of(new CertificateExtraction.Point(miligramos, "mg", "50 g", "83", "2", false, 1,
                        Confidence.ALTA)), 10, 10));

        try {
            subir(PdfDePrueba.conPaginas(1, "masas-" + UUID.randomUUID()))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.propuesta.incertidumbres.length()").value(2))
                    .andExpect(jsonPath("$.propuesta.incertidumbres[0].idUnidad").value(unidadDe("masa", "g").toString()))
                    .andExpect(jsonPath("$.propuesta.incertidumbres[0].incertidumbre").value(0.083))
                    .andExpect(jsonPath("$.propuesta.incertidumbres[0].unidadLeida").value("mg"))
                    .andExpect(jsonPath("$.propuesta.incertidumbres[0].nota").value("Convertida desde 83 mg"))
                    .andExpect(jsonPath("$.propuesta.incertidumbres[0].dudoso").value(false))
                    .andExpect(jsonPath("$.propuesta.incertidumbres[1].idUnidad").value(unidadDe("masa", "kg").toString()))
                    .andExpect(jsonPath("$.propuesta.incertidumbres[1].incertidumbre").value(0.000083));
        } finally {
            jdbc.update("DELETE FROM patron_verificacion WHERE k_id_equipo_patron = ?", patron);
            jdbc.update("DELETE FROM verificacion_tipo_equipo WHERE k_id_tipo_equipo = ?", tipo);
            jdbc.update("DELETE FROM tipo_equipo WHERE k_id_tipo_equipo = ?", tipo);
        }
    }
}

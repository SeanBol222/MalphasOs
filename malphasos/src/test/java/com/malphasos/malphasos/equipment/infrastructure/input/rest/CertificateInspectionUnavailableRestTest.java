package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.output.CertificatePdfPort;
import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.exception.CertificatePdfInvalidException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.infrastructure.output.certificate.HijosFalsos;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Cuando el PDF de un certificado no se pudo revisar ahora, y no por el archivo (V77): 503 ERR_EQUIPMENT_040 con
 * {@code Retry-After}, sin guardar nada, por cada motivo —la cola llena, la espera acabada, el proceso que no
 * arranca—, y que un hijo que se queda sin tiempo con el archivo sigue siendo un 400 ERR_EQUIPMENT_031. El puerto del
 * PDF se sustituye por un inspector de verdad que lanza hijos falsos. Todo inventado; borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CertificateInspectionUnavailableRestTest {

    private static final String RUTA = "/v1/api/reference-standards";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private CertificatePdfPort revision;

    private UUID patron;
    private final List<String> huellas = new ArrayList<>();

    @BeforeEach
    void unPatron() throws Exception {
        String creado = mockMvc.perform(post(RUTA).contentType(MediaType.APPLICATION_JSON).content("""
                        {"nombre": "Patrón de ejemplo ocupado", "serie": "OCUP-%d", "certificado": "CAL-1",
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

    private void conLaRevision(CertificatePdfPort inspector) {
        when(revision.countPages(any())).thenAnswer(llamada -> inspector.countPages(llamada.getArgument(0)));
    }

    private ResultActions subir(byte[] pdf) throws Exception {
        huellas.add(CertificateFile.huellaDe(pdf));
        return mockMvc.perform(multipart(RUTA + "/" + patron + "/certificate-readings")
                .file(new MockMultipartFile("archivo", "c.pdf", "application/pdf", pdf))
                .param("leer", "false"));
    }

    private void ahoraNo(byte[] pdf, String segundos) throws Exception {
        subir(pdf)
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", segundos))
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_040"))
                .andExpect(jsonPath("$.details[0]")
                        .value("El certificado no se pudo revisar ahora; inténtelo de nuevo en un momento."));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM archivo_certificado WHERE k_huella = ?", Integer.class,
                CertificateFile.huellaDe(pdf))).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lectura_certificado WHERE k_id_equipo_patron = ?",
                Integer.class, patron)).isZero();
    }

    @Test
    @DisplayName("la cola de revisiones llena: 503 ERR_EQUIPMENT_040, volver tras el tiempo de una revisión")
    void colaLlena() throws Exception {
        conLaRevision(HijosFalsos.colaLlena());

        ahoraNo(PdfDePrueba.conPaginas(1, "cola-" + UUID.randomUUID()), "2");
    }

    @Test
    @DisplayName("la espera de turno acabada: 503 ERR_EQUIPMENT_040, volver tras el tiempo de una revisión")
    void esperaAcabada() throws Exception {
        CertificatePdfPort dormido = HijosFalsos.dormidoConPocaEspera();
        conLaRevision(dormido);
        CompletableFuture<Void> ocupa = CompletableFuture.runAsync(() -> {
            try {
                dormido.countPages(PdfDePrueba.conPaginas(1, "ocupa"));
            } catch (CertificatePdfInvalidException esperado) {
                // El hijo dormido se mata a su tiempo.
            }
        });
        Thread.sleep(300);

        ahoraNo(PdfDePrueba.conPaginas(1, "espera-" + UUID.randomUUID()), "2");
        ocupa.get(30, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("el proceso que lo abre no arranca: 503 ERR_EQUIPMENT_040, volver en unos segundos")
    void noArranca() throws Exception {
        conLaRevision(HijosFalsos.sinArrancar());

        ahoraNo(PdfDePrueba.conPaginas(1, "arranca-" + UUID.randomUUID()), "10");
    }

    @Test
    @DisplayName("un hijo que se queda sin tiempo con el archivo sigue siendo el archivo: 400 ERR_EQUIPMENT_031")
    void sinTiempoConElArchivo() throws Exception {
        conLaRevision(HijosFalsos.dormidoConElArchivo());

        subir(PdfDePrueba.conPaginas(1, "lento-" + UUID.randomUUID()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_031"))
                .andExpect(header().doesNotExist("Retry-After"));
    }
}

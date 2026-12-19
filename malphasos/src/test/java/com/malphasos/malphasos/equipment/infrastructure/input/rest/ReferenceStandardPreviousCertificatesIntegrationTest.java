package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Instant;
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
import org.springframework.test.web.servlet.MockMvc;

/**
 * El {@code PATCH} de siempre archiva el certificado que sale cuando cambia su número (V77, R9), y las respuestas lo
 * dicen: {@code certificadoPdf} y {@code certificadosAnteriores}. Contra PostgreSQL real; borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ReferenceStandardPreviousCertificatesIntegrationTest {

    private static final String RUTA = "/v1/api/reference-standards";
    private static final String HUELLA = "9".repeat(63) + "a";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    private UUID patron;
    private String serie;

    @BeforeEach
    void unPatronConSuPdf() throws Exception {
        serie = "PREV-" + System.nanoTime();
        String creado = mockMvc.perform(post(RUTA).contentType(MediaType.APPLICATION_JSON).content(cuerpo("CAL-1")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        patron = UUID.fromString(JsonPath.read(creado, "$.id"));
        jdbc.update("INSERT INTO archivo_certificado (k_huella, b_contenido, n_nombre_archivo, i_paginas, i_tamano_bytes,"
                + " f_subido) VALUES (?, ?, 'certificado-viejo.pdf', 2, 3, ?)", HUELLA, new byte[] {1, 2, 3},
                Timestamp.from(Instant.parse("2026-01-10T12:00:00Z")));
        jdbc.update("UPDATE equipo_patron SET k_huella_certificado = ? WHERE k_id_equipo_patron = ?", HUELLA, patron);
    }

    @AfterEach
    void borrarLoInsertado() {
        jdbc.update("DELETE FROM certificado_anterior_patron WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM archivo_certificado WHERE k_huella = ?", HUELLA);
    }

    private String cuerpo(String certificado) {
        return """
                {"nombre": "Termohigrómetro patrón", "serie": "%s", "certificado": "%s",
                 "vencimientoCertificado": "2027-03-31", "empresaCalibradora": "Laboratorio de ejemplo",
                 "fechaCalibracion": "2026-03-01"}
                """.formatted(serie, certificado);
    }

    @Test
    @DisplayName("el GET dice el PDF vigente y ningún anterior")
    void elPdfVigente() throws Exception {
        mockMvc.perform(get(RUTA + "/" + patron))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificadoPdf.huella").value(HUELLA))
                .andExpect(jsonPath("$.certificadoPdf.nombre").value("certificado-viejo.pdf"))
                .andExpect(jsonPath("$.certificadoPdf.paginas").value(2))
                .andExpect(jsonPath("$.certificadoPdf.tamanoBytes").value(3))
                .andExpect(jsonPath("$.certificadoPdf.subido").value("2026-01-10T12:00:00Z"))
                .andExpect(jsonPath("$.certificadoPdf.subidoPor").isEmpty())
                .andExpect(jsonPath("$.certificadosAnteriores", hasSize(0)));
    }

    @Test
    @DisplayName("cambiar el número con el formulario archiva el que sale con su PDF, y el patrón queda sin PDF")
    void renovarAMano() throws Exception {
        mockMvc.perform(patch(RUTA + "/" + patron).contentType(MediaType.APPLICATION_JSON).content(cuerpo("CAL-2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificado").value("CAL-2"))
                .andExpect(jsonPath("$.certificadoPdf").isEmpty())
                .andExpect(jsonPath("$.certificadosAnteriores", hasSize(1)))
                .andExpect(jsonPath("$.certificadosAnteriores[0].certificado").value("CAL-1"))
                .andExpect(jsonPath("$.certificadosAnteriores[0].empresaCalibradora").value("Laboratorio de ejemplo"))
                .andExpect(jsonPath("$.certificadosAnteriores[0].fechaCalibracion").value("2026-03-01"))
                .andExpect(jsonPath("$.certificadosAnteriores[0].vencimiento").value("2027-03-31"))
                .andExpect(jsonPath("$.certificadosAnteriores[0].reemplazado").isNotEmpty())
                .andExpect(jsonPath("$.certificadosAnteriores[0].pdf.huella").value(HUELLA))
                .andExpect(jsonPath("$.certificadosAnteriores[0].pdf.nombre").value("certificado-viejo.pdf"));

        mockMvc.perform(get(RUTA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + patron + "')].certificadosAnteriores[0].certificado")
                        .value("CAL-1"));
    }

    @Test
    @DisplayName("corregir sin cambiar el número conserva el PDF y no archiva nada")
    void corregirSinRenovar() throws Exception {
        mockMvc.perform(patch(RUTA + "/" + patron).contentType(MediaType.APPLICATION_JSON).content(cuerpo("CAL-1")
                        .replace("Termohigrómetro patrón", "Termohigrómetro de referencia")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificadoPdf.huella").value(HUELLA))
                .andExpect(jsonPath("$.certificadosAnteriores", hasSize(0)));
    }
}

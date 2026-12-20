package com.malphasos.malphasos.bootstrap.config.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.input.StandardCertificateServicePort;
import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hamcrest.Matchers;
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
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * El certificado de un patrón con la seguridad encendida (QA, segunda ronda completa, 2026-12-20): la respuesta de
 * confirmar no trae los PDF a quien no tiene {@code equipment-certificate.read}, una sesión cuyo sujeto no es una
 * persona sube igual (queda sin operador), y el PDF sale con nosniff. Los datos son inventados; borra lo que inserta.
 */
@SpringBootTest(properties = {"app.security.enabled=true", "app.security.client-id=malphasos-api"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StandardCertificateSecurityQaTest {

    private static final String RUTA = "/v1/api/reference-standards";
    private static final String HUELLA = "8".repeat(63) + "c";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoSpyBean private StandardCertificateServicePort certificados;

    private UUID patron;
    private UUID lectura;
    private final List<String> huellas = new ArrayList<>();

    @BeforeEach
    void unPatronConUnaLectura() {
        when(jwtDecoder.decode(anyString())).thenAnswer(invocacion -> {
            String valor = invocacion.getArgument(0, String.class);
            return Jwt.withTokenValue("token").header("alg", "none").issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(300)).claim("sub", "no-es-una-persona")
                    .claim("resource_access", Map.of("malphasos-api",
                            Map.of("roles", List.of(valor.isEmpty() ? new String[0] : valor.split("~")))))
                    .build();
        });

        patron = UUID.randomUUID();
        lectura = UUID.randomUUID();
        huellas.add(HUELLA);
        jdbc.update("INSERT INTO archivo_certificado (k_huella, b_contenido, n_nombre_archivo, i_paginas,"
                + " i_tamano_bytes, f_subido) VALUES (?, ?, 'c.pdf', 1, 3, ?)", HUELLA, new byte[] {1, 2, 3},
                Timestamp.from(Instant.now()));
        jdbc.update("INSERT INTO equipo_patron (k_id_equipo_patron, n_nombre, k_serie, n_certificado,"
                + " f_vencimiento_certificado, b_estado_activo, k_huella_certificado) VALUES (?, 'Termómetro', ?, 'C-1',"
                + " ?, true, ?)", patron, "SEG-" + System.nanoTime(), LocalDate.of(2027, 1, 31), HUELLA);
        jdbc.update("INSERT INTO lectura_certificado (k_id_lectura, k_id_equipo_patron, k_huella_certificado, n_estado,"
                + " f_lectura) VALUES (?, ?, ?, 'SUBIDA', ?)", lectura, patron, HUELLA, Timestamp.from(Instant.now()));
        clearInvocations(certificados);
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

    private static RequestPostProcessor con(String... autoridades) {
        return request -> {
            request.addHeader("Authorization", "Bearer " + String.join("~", autoridades));
            return request;
        };
    }

    @Test
    @DisplayName("confirmar sin equipment-certificate.read responde el patrón sin sus PDF, y no se consultan")
    void confirmarSinLectura() throws Exception {
        mockMvc.perform(post(RUTA + "/" + patron + "/certificates")
                        .with(con("equipment-certificate.write", "equipment.read"))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"idLectura": "%s", "certificado": "C-1", "vencimientoCertificado": "2027-01-31",
                                 "incertidumbres": [], "serieConfirmada": false}
                                """.formatted(lectura)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificadoPdf").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.certificadosAnteriores", Matchers.hasSize(0)));

        verify(certificados, never()).certificatesOf(any());
    }

    @Test
    @DisplayName("una sesión cuyo sujeto no es una persona sube igual, sin operador")
    void sujetoQueNoEsPersona() throws Exception {
        byte[] pdf = PdfDePrueba.conPaginas(1, "sujeto-" + System.nanoTime());
        huellas.add(CertificateFile.huellaDe(pdf));

        mockMvc.perform(multipart(RUTA + "/" + patron + "/certificate-readings")
                        .file(new MockMultipartFile("archivo", "c.pdf", "application/pdf", pdf))
                        .param("leer", "false")
                        .with(con("equipment-certificate.write")))
                .andExpect(status().isCreated());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM lectura_certificado WHERE k_id_equipo_patron = ?"
                + " AND k_id_operador IS NULL AND k_huella_certificado = ?", Integer.class, patron,
                CertificateFile.huellaDe(pdf))).isEqualTo(1);
    }

    @Test
    @DisplayName("el PDF sale con nosniff y sin caché, también con la seguridad encendida")
    void elPdfConSusCabeceras() throws Exception {
        mockMvc.perform(get(RUTA + "/" + patron + "/certificates/" + HUELLA)
                        .with(con("equipment-certificate.read")))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", Matchers.containsString("no-store")));
    }
}

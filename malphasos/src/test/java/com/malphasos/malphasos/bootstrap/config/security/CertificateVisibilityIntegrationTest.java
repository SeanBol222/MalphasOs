package com.malphasos.malphasos.bootstrap.config.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.input.StandardCertificateServicePort;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hamcrest.Matchers;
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
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * El PDF del certificado de un patrón y sus anteriores solo salen en la respuesta del patrón para quien tiene
 * {@code equipment-certificate.read} (V77, R11): las cuentas de los clientes leen el catálogo con
 * {@code equipment.read} y reciben {@code null} y una lista vacía, sin que se consulten. Con la seguridad encendida y
 * los roles tal como el realm los da a cada grupo. Contra PostgreSQL real; borra lo que inserta.
 */
@SpringBootTest(properties = {"app.security.enabled=true", "app.security.client-id=malphasos-api"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CertificateVisibilityIntegrationTest {

    private static final String RUTA = "/v1/api/reference-standards";
    private static final String HUELLA = "7".repeat(63) + "b";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoSpyBean private StandardCertificateServicePort certificados;

    private UUID patron;
    private String serie;

    @BeforeEach
    void unPatronConSuPdfYUnAnterior() {
        when(jwtDecoder.decode(anyString())).thenAnswer(invocacion -> {
            String valor = invocacion.getArgument(0, String.class);
            return Jwt.withTokenValue("token").header("alg", "none").issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(300)).claim("sub", "usuario")
                    .claim("resource_access", Map.of("malphasos-api",
                            Map.of("roles", List.of(valor.isEmpty() ? new String[0] : valor.split("~")))))
                    .build();
        });

        patron = UUID.randomUUID();
        serie = "VIS-" + System.nanoTime();
        jdbc.update("INSERT INTO archivo_certificado (k_huella, b_contenido, n_nombre_archivo, i_paginas,"
                + " i_tamano_bytes, f_subido) VALUES (?, ?, 'c.pdf', 1, 3, ?)", HUELLA, new byte[] {1, 2, 3},
                Timestamp.from(Instant.now()));
        jdbc.update("INSERT INTO equipo_patron (k_id_equipo_patron, n_nombre, k_serie, n_certificado,"
                + " f_vencimiento_certificado, b_estado_activo, k_huella_certificado) VALUES (?, 'Termómetro', ?, 'C-1',"
                + " ?, true, ?)", patron, serie, LocalDate.of(2027, 1, 31), HUELLA);
        jdbc.update("INSERT INTO certificado_anterior_patron (k_id_certificado_anterior, k_id_equipo_patron,"
                + " n_certificado, f_vencimiento, k_huella_certificado, f_reemplazado) VALUES (?, ?, 'C-0', ?, ?, ?)",
                UUID.randomUUID(), patron, LocalDate.of(2026, 1, 31), HUELLA, Timestamp.from(Instant.now()));
        clearInvocations(certificados);
    }

    @AfterEach
    void borrarLoInsertado() {
        jdbc.update("DELETE FROM certificado_anterior_patron WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM archivo_certificado WHERE k_huella = ?", HUELLA);
    }

    private static RequestPostProcessor comoElGrupo(String grupo) {
        return request -> {
            request.addHeader("Authorization", "Bearer " + String.join("~", RealmFixture.rolesDelGrupo(grupo)));
            return request;
        };
    }

    @ParameterizedTest(name = "{0} ve el PDF y los anteriores")
    @ValueSource(strings = {"admins", "engineers"})
    @DisplayName("administradores e ingenieros ven el PDF vigente y los anteriores")
    void losDeLaCasaLosVen(String grupo) throws Exception {
        mockMvc.perform(get(RUTA + "/" + patron).with(comoElGrupo(grupo)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificadoPdf.huella").value(HUELLA))
                .andExpect(jsonPath("$.certificadosAnteriores", Matchers.hasSize(1)));
        mockMvc.perform(get(RUTA).with(comoElGrupo(grupo)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + patron + "')].certificadoPdf.huella").value(HUELLA));
    }

    @Test
    @DisplayName("la cuenta de un cliente lee el patrón sin su PDF ni sus anteriores, y no se consultan")
    void elClienteNoLosVe() throws Exception {
        mockMvc.perform(get(RUTA + "/" + patron).with(comoElGrupo("clients")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serie").value(serie))
                .andExpect(jsonPath("$.certificadoPdf").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.certificadosAnteriores", Matchers.hasSize(0)));
        mockMvc.perform(get(RUTA).with(comoElGrupo("clients")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + patron + "')].certificadoPdf").value(Matchers.contains(
                        Matchers.nullValue())));

        verify(certificados, never()).certificatesOf(any());
    }

    @Test
    @DisplayName("la respuesta de una escritura tampoco los trae para quien solo tiene equipment.write")
    void laEscrituraSinLecturaDelCertificado() throws Exception {
        mockMvc.perform(patch(RUTA + "/" + patron + "/uncertainties")
                        .with(request -> {
                            request.addHeader("Authorization", "Bearer equipment.write~equipment.read");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON).content("{\"incertidumbres\": []}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificadoPdf").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.certificadosAnteriores", Matchers.hasSize(0)));

        verify(certificados, never()).certificatesOf(any());
    }

    @Test
    @DisplayName("la respuesta de una escritura de un ingeniero sí los trae")
    void laEscrituraDeUnIngeniero() throws Exception {
        mockMvc.perform(patch(RUTA + "/" + patron + "/uncertainties").with(comoElGrupo("engineers"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"incertidumbres\": []}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificadoPdf.huella").value(HUELLA));
    }
}

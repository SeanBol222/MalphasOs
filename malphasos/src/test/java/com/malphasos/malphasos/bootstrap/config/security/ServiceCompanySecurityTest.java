package com.malphasos.malphasos.bootstrap.config.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.company.application.ports.input.ServiceCompanyServicePort;
import com.malphasos.malphasos.company.application.services.serviceCompany.commands.SaveServiceCompanyCommand;
import com.malphasos.malphasos.company.domain.serviceCompany.CompanyDetails;
import com.malphasos.malphasos.company.domain.serviceCompany.ServiceCompany;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Quién lee y quién escribe los datos de la empresa, con la aclaración del informe de calibración (V73) dentro: con
 * la seguridad encendida y el token pasando por el converter de verdad, como {@link SecurityIntegrationTest}.
 *
 * <p>Ninguna prueba tocaba la seguridad de {@code /company}. El servicio es un doble que <b>acepta</b> el guardado: si
 * la anotación faltara, la petición prohibida respondería 200 y la prueba lo vería; no puede pasar por el camino de
 * un servicio que rechaza.
 */
@SpringBootTest(properties = {"app.security.enabled=true", "app.security.client-id=malphasos-api"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ServiceCompanySecurityTest {

    private static final String RUTA = "/v1/api/company";
    private static final String CUERPO = """
            {"nombre": "Ejemplo S.A.S.", "aclaracionCalibracion": "La de la calibración"}
            """;

    @Autowired private MockMvc mockMvc;

    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoBean private ServiceCompanyServicePort servicio;

    private static final ServiceCompany EMPRESA = ServiceCompany.rehydrate(UUID.randomUUID(),
            new CompanyDetails("Ejemplo S.A.S.", null, null, null, List.of(), null, null, null, "La del técnico",
                    "La de la calibración", null, null),
            null);

    @BeforeEach
    void preparar() {
        when(jwtDecoder.decode(anyString())).thenAnswer(invocacion -> {
            String valor = invocacion.getArgument(0, String.class);
            String[] roles = valor.isEmpty() ? new String[0] : valor.split("~");

            return Jwt.withTokenValue("token")
                    .header("alg", "none")
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(300))
                    .claim("sub", "usuario")
                    .claim("resource_access", Map.of(RealmFixture.CLIENT_API, Map.of("roles", List.of(roles))))
                    .build();
        });
        // El camino que aceptaría: lo que la autorización tiene que cortar antes.
        when(servicio.find()).thenReturn(Optional.of(EMPRESA));
        when(servicio.save(any())).thenReturn(EMPRESA);
    }

    private static RequestPostProcessor conRoles(String... roles) {
        return request -> {
            request.addHeader("Authorization", "Bearer " + String.join("~", roles));
            return request;
        };
    }

    private static RequestPostProcessor comoElGrupo(String grupo) {
        return conRoles(RealmFixture.rolesDelGrupo(grupo).toArray(String[]::new));
    }

    private static MockHttpServletRequestBuilder guardar() {
        return patch(RUTA).contentType(MediaType.APPLICATION_JSON).content(CUERPO);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"admins", "super"})
    @DisplayName("el administrador y el SuperUsuario leen la aclaración del informe de calibración y la escriben")
    void administradorYSuperUsuario(String quien) throws Exception {
        RequestPostProcessor token = quien.equals("super") ? conRoles("super.admin.full") : comoElGrupo(quien);

        mockMvc.perform(get(RUTA).with(token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aclaracionCalibracion").value("La de la calibración"));
        mockMvc.perform(guardar().with(token)).andExpect(status().isOk());

        ArgumentCaptor<SaveServiceCompanyCommand> comando = ArgumentCaptor.forClass(SaveServiceCompanyCommand.class);
        verify(servicio).save(comando.capture());
        assertThat(comando.getValue().aclaracionCalibracion()).isEqualTo("La de la calibración");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"engineers", "clients"})
    @DisplayName("el ingeniero y la cuenta de un cliente no leen la empresa ni la escriben")
    void ingenieroYCliente(String grupo) throws Exception {
        mockMvc.perform(get(RUTA).with(comoElGrupo(grupo))).andExpect(status().isForbidden());
        mockMvc.perform(guardar().with(comoElGrupo(grupo))).andExpect(status().isForbidden());

        verify(servicio, never()).save(any());
    }

    @Test
    @DisplayName("company.read la lee, con la aclaración del informe de calibración, pero no la escribe")
    void lecturaNoEscribe() throws Exception {
        mockMvc.perform(get(RUTA).with(conRoles("company.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aclaracionCalibracion").value("La de la calibración"));
        mockMvc.perform(guardar().with(conRoles("company.read"))).andExpect(status().isForbidden());

        verify(servicio, never()).save(any());
    }

    @Test
    @DisplayName("company.write la escribe, y sin token no entra nadie")
    void escrituraYSinToken() throws Exception {
        mockMvc.perform(guardar().with(conRoles("company.write"))).andExpect(status().isOk());
        verify(servicio).save(any());

        mockMvc.perform(guardar()).andExpect(status().isUnauthorized());
        mockMvc.perform(get(RUTA)).andExpect(status().isUnauthorized());
    }
}

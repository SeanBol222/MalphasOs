package com.malphasos.malphasos.person;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.person.application.model.identity.PersonIdentityRequest;
import com.malphasos.malphasos.person.application.ports.output.PersonIdentityPort;
import com.malphasos.malphasos.person.domain.exception.KeycloakConnectionException;
import com.malphasos.malphasos.person.domain.person.PersonType;
import com.malphasos.malphasos.person.domain.person.RoleType;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * La contraseña temporal generada (2026-12-18), de la petición HTTP a la base, con el servicio de verdad y
 * solo Keycloak sustituido por un doble. Las pruebas del controlador sustituyen el servicio, y las del
 * servicio no pasan por la deserialización: ninguna de las dos ve que una {@code password} mandada desde fuera
 * en el cuerpo se descarte de verdad y que la que llega a Keycloak sea la que vuelve en la respuesta.
 *
 * <p>Comprueba también que ni la contraseña ni su forma escrita acaban en la salida del proceso (R2), y que
 * un alta que falla al guardar no la devuelve (R6). La salida se mira desde el comienzo de cada prueba: la
 * captura acumula la de la clase entera, y MockMvc imprime la petición y la respuesta de una prueba que falla,
 * de modo que sin ese corte un fallo ajeno tumbaría las demás.
 *
 * <p>La base la comparten otras clases: cada prueba usa cédulas y correos propios y borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class GeneratedPasswordIntegrationTest {

    /** La que mandaría un cliente viejo o malicioso: no debe llegar a ningún sitio. */
    private static final String DE_FUERA = "Elegida-Por-Fuera-99";

    /** La forma de la generada: cuatro grupos de cuatro del alfabeto sin parecidos. */
    private static final String FORMA = "[2-9A-HJ-NP-Za-km-z]{4}(-[2-9A-HJ-NP-Za-km-z]{4}){3}";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean private PersonIdentityPort personIdentityPort;

    private final List<UUID> personas = new ArrayList<>();

    @AfterEach
    void limpiar() {
        for (UUID persona : personas) {
            jdbcTemplate.update("DELETE FROM telefono_persona WHERE k_identificador = ?", persona);
            jdbcTemplate.update("DELETE FROM correo_persona WHERE k_identificador = ?", persona);
            jdbcTemplate.update("DELETE FROM persona WHERE k_identificador = ?", persona);
        }
    }

    private static String unico() {
        return String.format("%010d", Math.floorMod(System.nanoTime(), 10_000_000_000L));
    }

    private static String alta(String cedula, String correo) {
        return """
                {"cedula":"%s","primerNombre":"Ada","primerApellido":"Lovelace",
                 "nombreUsuario":"ada%s","password":"%s",
                 "emailPersonList":[{"correoPersona":"%s"}]}
                """.formatted(cedula, cedula, DE_FUERA, correo);
    }

    private UUID unaPersonaEnLaBase(PersonType tipo, String correo) {
        UUID persona = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO persona (k_identificador, k_cedula, n_primer_nombre, n_primer_apellido, t_tipo_persona,
                                     b_estado_activo)
                VALUES (?, ?, 'Grace', 'Hopper', ?, true)
                """,
                persona, unico(), tipo.name());
        personas.add(persona);
        if (correo != null) {
            jdbcTemplate.update(
                    """
                    INSERT INTO correo_persona (k_id_correo_persona, n_correo_persona, k_identificador, b_estado_activo,
                                                b_principal)
                    VALUES (?, ?, ?, true, false)
                    """,
                    UUID.randomUUID(), correo, persona);
        }
        return persona;
    }

    private static JsonNode cuerpo(MvcResult resultado) throws Exception {
        return JsonMapper.builder().build().readTree(resultado.getResponse().getContentAsString());
    }

    @Test
    @DisplayName("el alta descarta la contraseña que llega en el cuerpo: Keycloak recibe la generada y es la que se devuelve")
    void altaDescartaLaDeFuera(CapturedOutput salida) throws Exception {
        int desde = salida.getAll().length();
        UUID enKeycloak = UUID.randomUUID();
        personas.add(enKeycloak);
        when(personIdentityPort.createUser(any(), any())).thenReturn(enKeycloak.toString());
        String cedula = unico();

        MvcResult resultado = mockMvc.perform(post("/v1/api/persons/supervisors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(alta(cedula, "qa-alta-" + cedula + "@example.com")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.persona.identificador").value(enKeycloak.toString()))
                .andExpect(jsonPath("$.nombreUsuario").value("ada" + cedula))
                .andReturn();

        ArgumentCaptor<PersonIdentityRequest> aKeycloak = ArgumentCaptor.forClass(PersonIdentityRequest.class);
        verify(personIdentityPort).createUser(aKeycloak.capture(), eq(RoleType.SUPERVISOR));
        String devuelta = cuerpo(resultado).path("passwordTemporal").asString();

        assertThat(aKeycloak.getValue().password()).isNotEqualTo(DE_FUERA).matches(FORMA).isEqualTo(devuelta);
        assertThat(resultado.getResponse().getContentAsString()).doesNotContain(DE_FUERA);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM persona WHERE k_identificador = ?", Integer.class, enKeycloak))
                .isEqualTo(1);
        // Una cuenta recién creada no tiene sesiones que cerrar: solo restablecer las cierra.
        verify(personIdentityPort, never()).closeSessions(anyString());
        // R2: ni la generada ni la de fuera quedan en la salida del proceso.
        assertThat(salida.getAll().substring(desde)).doesNotContain(devuelta).doesNotContain(DE_FUERA);
    }

    @Test
    @DisplayName("si el alta falla al guardar se borra el usuario de Keycloak y la respuesta no trae la contraseña")
    void altaFallidaNoDevuelveLaContrasena(CapturedOutput salida) throws Exception {
        int desde = salida.getAll().length();
        // La cédula ya está en la base: el guardado choca con UQ_cedula después de crear el usuario.
        UUID existente = unaPersonaEnLaBase(PersonType.SUPERVISOR, null);
        String cedula = jdbcTemplate.queryForObject(
                "SELECT k_cedula FROM persona WHERE k_identificador = ?", String.class, existente);
        UUID enKeycloak = UUID.randomUUID();
        when(personIdentityPort.createUser(any(), any())).thenReturn(enKeycloak.toString());

        MvcResult resultado = mockMvc.perform(post("/v1/api/persons/supervisors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(alta(cedula, "qa-falla-" + cedula + "@example.com")))
                .andReturn();

        ArgumentCaptor<PersonIdentityRequest> aKeycloak = ArgumentCaptor.forClass(PersonIdentityRequest.class);
        verify(personIdentityPort).createUser(aKeycloak.capture(), any());
        String generada = aKeycloak.getValue().password();

        assertThat(resultado.getResponse().getStatus()).isGreaterThanOrEqualTo(400);
        assertThat(resultado.getResponse().getContentAsString())
                .doesNotContain(generada)
                .doesNotContain("passwordTemporal");
        verify(personIdentityPort).deleteUser(enKeycloak.toString());
        assertThat(salida.getAll().substring(desde)).doesNotContain(generada);
    }

    @Test
    @DisplayName("restablecer descarta la contraseña que llega en el cuerpo: Keycloak recibe la generada y es la que se devuelve")
    void restablecerDescartaLaDeFuera(CapturedOutput salida) throws Exception {
        int desde = salida.getAll().length();
        UUID persona = unaPersonaEnLaBase(PersonType.SUPERVISOR, "qa-reset-" + unico() + "@example.com");
        when(personIdentityPort.findUserName(persona.toString())).thenReturn(Optional.of("ghopper"));

        MvcResult resultado = mockMvc.perform(patch("/v1/api/persons/{id}/password", persona)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"" + DE_FUERA + "\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.nombreUsuario").value("ghopper"))
                .andReturn();

        ArgumentCaptor<String> aKeycloak = ArgumentCaptor.forClass(String.class);
        InOrder orden = inOrder(personIdentityPort);
        orden.verify(personIdentityPort).resetPassword(eq(persona.toString()), aKeycloak.capture());
        // Las sesiones se cierran después de poner la contraseña (2026-12-18).
        orden.verify(personIdentityPort).closeSessions(persona.toString());
        String devuelta = cuerpo(resultado).path("passwordTemporal").asString();

        assertThat(aKeycloak.getValue()).isNotEqualTo(DE_FUERA).matches(FORMA).isEqualTo(devuelta);
        assertThat(salida.getAll().substring(desde)).doesNotContain(devuelta).doesNotContain(DE_FUERA);
    }

    @Test
    @DisplayName("restablecer a quien no tiene cuenta responde 404 sin generar ni llamar a Keycloak para ponerla")
    void restablecerSinCuenta() throws Exception {
        UUID persona = unaPersonaEnLaBase(PersonType.SUPERVISOR, "qa-sin-cuenta-" + unico() + "@example.com");
        when(personIdentityPort.findUserName(persona.toString())).thenReturn(Optional.empty());

        String respuesta = mockMvc.perform(patch("/v1/api/persons/{id}/password", persona))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_KEYCLOAK_007"))
                .andReturn().getResponse().getContentAsString();

        verify(personIdentityPort, never()).resetPassword(anyString(), anyString());
        verify(personIdentityPort, never()).closeSessions(anyString());
        assertThat(respuesta).doesNotContain("passwordTemporal");
    }

    @Test
    @DisplayName("dar acceso descarta la contraseña que llega en el cuerpo: Keycloak recibe la generada y es la que se devuelve")
    void darAccesoDescartaLaDeFuera(CapturedOutput salida) throws Exception {
        int desde = salida.getAll().length();
        String correo = "qa-acceso-" + unico() + "@example.com";
        UUID persona = unaPersonaEnLaBase(PersonType.SUPERVISOR, correo);
        UUID enKeycloak = UUID.randomUUID();
        personas.add(0, enKeycloak);
        when(personIdentityPort.findUserName(anyString())).thenReturn(Optional.empty());
        when(personIdentityPort.createUser(any(), any())).thenReturn(enKeycloak.toString());

        MvcResult resultado = mockMvc.perform(post("/v1/api/persons/{id}/account", persona)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombreUsuario\":\"ghopper\",\"password\":\"" + DE_FUERA + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.persona.identificador").value(enKeycloak.toString()))
                .andExpect(jsonPath("$.nombreUsuario").value("ghopper"))
                .andReturn();

        ArgumentCaptor<PersonIdentityRequest> aKeycloak = ArgumentCaptor.forClass(PersonIdentityRequest.class);
        verify(personIdentityPort).createUser(aKeycloak.capture(), eq(RoleType.SUPERVISOR));
        String devuelta = cuerpo(resultado).path("passwordTemporal").asString();

        assertThat(aKeycloak.getValue().password()).isNotEqualTo(DE_FUERA).matches(FORMA).isEqualTo(devuelta);
        assertThat(aKeycloak.getValue().email()).isEqualTo(correo);
        verify(personIdentityPort, never()).closeSessions(anyString());
        assertThat(salida.getAll().substring(desde)).doesNotContain(devuelta).doesNotContain(DE_FUERA);
    }

    @Test
    @DisplayName("si no se pueden cerrar las sesiones, restablecer falla y la respuesta no trae la contraseña ya puesta")
    void restablecerConCierreFallido(CapturedOutput salida) throws Exception {
        int desde = salida.getAll().length();
        UUID persona = unaPersonaEnLaBase(PersonType.SUPERVISOR, "qa-cierre-" + unico() + "@example.com");
        when(personIdentityPort.findUserName(persona.toString())).thenReturn(Optional.of("ghopper"));
        doThrow(new KeycloakConnectionException("keycloak caido")).when(personIdentityPort).closeSessions(anyString());

        MvcResult resultado = mockMvc.perform(patch("/v1/api/persons/{id}/password", persona)).andReturn();

        ArgumentCaptor<String> aKeycloak = ArgumentCaptor.forClass(String.class);
        verify(personIdentityPort).resetPassword(eq(persona.toString()), aKeycloak.capture());
        String puesta = aKeycloak.getValue();

        assertThat(resultado.getResponse().getStatus()).isGreaterThanOrEqualTo(500);
        assertThat(resultado.getResponse().getContentAsString())
                .doesNotContain(puesta)
                .doesNotContain("passwordTemporal");
        assertThat(salida.getAll().substring(desde)).doesNotContain(puesta);
    }
}

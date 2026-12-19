package com.malphasos.malphasos.bootstrap.config.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.person.application.model.account.PersonCredentials;
import com.malphasos.malphasos.person.application.model.account.TemporaryCredentials;
import com.malphasos.malphasos.person.application.ports.input.PersonServicePort;
import com.malphasos.malphasos.person.domain.person.Person;
import com.malphasos.malphasos.person.domain.person.PersonType;
import java.time.Instant;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Comprueba que la protección de los endpoints funciona de verdad: sin token no se entra, con un
 * token que no lleva el permiso exigido tampoco, y quien lleva el permiso de un recurso no entra en
 * los de otro.
 *
 * <p>Es la única prueba que enciende la seguridad; las demás la dejan apagada para centrarse en su
 * propia capa. Aquí el decodificador de JWT se sustituye por un doble, de modo que no hace falta un
 * Keycloak en marcha: lo que se verifica es la cadena de filtros y la traducción de roles, no la
 * criptografía de la firma.
 *
 * <p>Los roles llegan en {@code resource_access.<client>.roles}, tal como los publica Keycloak.
 * Salvo donde se diga lo contrario, los tokens se construyen con ese claim y <b>sin</b>
 * {@code .authorities(...)}: así la petición atraviesa {@link KeycloakRoleConverter} y la expansión
 * del administrador se ejercita de verdad. Fijar las autoridades a mano se salta el converter y solo
 * prueba la jerarquía declarada en {@link SecurityConfig}.
 *
 * <p>Cada operación exige únicamente la autoridad de su recurso. Antes todas exigían
 * {@code admin.full}, que el realm solo daba al grupo de administradores: ingenieros y clientes
 * autenticaban bien y recibían 403 en todo.
 */
@SpringBootTest(properties = {"app.security.enabled=true", "app.security.client-id=malphasos-api"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SecurityIntegrationTest {

    private static final String CLIENT_ID = "malphasos-api";

    /** Identificador cualquiera: ninguna de estas pruebas depende de que el recurso exista. */
    private static final String ID = "11111111-1111-1111-1111-111111111111";

    @Autowired private MockMvc mockMvc;

    /** Sustituye al decodificador real para no depender de un emisor accesible. */
    @MockitoBean private JwtDecoder jwtDecoder;

    @MockitoBean private PersonServicePort personServicePort;

    /**
     * La persona sobre la que se escribe en estas pruebas es un representante de cliente.
     *
     * <p>Desde que la escalera de usuarios existe, escribir sobre alguien depende de <b>qué es</b>
     * esa persona: {@code PersonWriteGuard} la consulta antes de dejar pasar. Sin este doble el
     * puerto devuelve {@code null} y la peticion muere con un 500 que se leeria como un fallo de
     * autorizacion.
     */
    /**
     * Un solo {@code @BeforeEach}: JUnit no garantiza en qué orden corren dos de la misma clase. Los dos
     * estubados son independientes, pero así no hay orden que adivinar.
     */
    @BeforeEach
    void preparar() {
        laPersonaDelIdentificadorEsUnRepresentante();
        lasOperacionesDeCuentaDevuelvenUna();
        elDecodificadorDevuelveLosRolesQuePideLaPeticion();
    }

    private void laPersonaDelIdentificadorEsUnRepresentante() {
        when(personServicePort.findById(any())).thenReturn(personaDeTipo(PersonType.SUPERVISOR));
    }

    /**
     * Las altas, «Dar acceso» y restablecer devuelven la contraseña generada (2026-12-18). Sin estos
     * estubados el doble devuelve {@code null}, el controlador no tiene qué responder y la petición muere
     * con un 500 que {@code autorizado} leería como un fallo, no como un acceso concedido.
     */
    private void lasOperacionesDeCuentaDevuelvenUna() {
        TemporaryCredentials cuenta = new TemporaryCredentials("sbolivar", "Abcd-Efgh-Jkmn-Pqrs");
        PersonCredentials conCuenta = new PersonCredentials(personaDeTipo(PersonType.SUPERVISOR), cuenta);
        when(personServicePort.registerEngineer(any())).thenReturn(conCuenta);
        when(personServicePort.registerAdmin(any())).thenReturn(conCuenta);
        when(personServicePort.registerSupervisor(any())).thenReturn(conCuenta);
        when(personServicePort.grantAccess(any(), any())).thenReturn(conCuenta);
        when(personServicePort.resetPassword(any())).thenReturn(cuenta);
    }

    /**
     * Un alta valida.
     *
     * <p>Tiene que serlo: la validacion del cuerpo se resuelve <b>antes</b> que
     * {@code @PreAuthorize}, de modo que un cuerpo incompleto responde 400 y tapa el 403 que estas
     * pruebas buscan. Con {@code {}} la prueba del super usuario pasaba sin ejercer nada.
     */
    private static final String ALTA_VALIDA =
            """
            {
              "cedula": "1000000001",
              "primerNombre": "Sean",
              "primerApellido": "Bolivar",
              "nombreUsuario": "sbolivar",
              "emailPersonList": [{"correoPersona": "sean@example.com"}]
            }
            """;

    /** Una edicion valida, por el mismo motivo que {@link #ALTA_VALIDA}. */
    private static final String EDICION_VALIDA =
            """
            {
              "cedula": "1000000001",
              "primerNombre": "Sean",
              "primerApellido": "Bolivar",
              "tipoPersona": "ENGINEER"
            }
            """;

    /** Edición que además promueve: el cuerpo pide un tipo del escalón de arriba. */
    private static final String PROMOCION_A_ADMIN =
            """
            {
              "cedula": "1000000001",
              "primerNombre": "Sean",
              "primerApellido": "Bolivar",
              "tipoPersona": "ADMIN"
            }
            """;

    private static final String PROMOCION_A_SUPER_ADMIN =
            """
            {
              "cedula": "1000000001",
              "primerNombre": "Sean",
              "primerApellido": "Bolivar",
              "tipoPersona": "SUPER_ADMIN"
            }
            """;

    /** Edición que no cambia el tipo: sigue siendo del escalón de abajo. */
    private static final String EDICION_DE_REPRESENTANTE =
            """
            {
              "cedula": "1000000001",
              "primerNombre": "Sean",
              "primerApellido": "Bolivar",
              "tipoPersona": "SUPERVISOR"
            }
            """;

    private static Person personaDeTipo(PersonType tipo) {
        Person persona = new Person();
        persona.setIdentificador(UUID.fromString(ID));
        persona.setTipoPersona(tipo);

        return persona;
    }

    /** Construye el claim con la forma exacta en que Keycloak publica los roles de un client. */
    private static Map<String, Object> resourceAccessWith(String... roles) {
        return Map.of(CLIENT_ID, Map.of("roles", List.of(roles)));
    }

    private static Jwt tokenCon(Map<String, Object> resourceAccess) {
        return Jwt.withTokenValue("token")
                .header("alg", "none")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("sub", "usuario")
                .claim("resource_access", resourceAccess)
                .build();
    }

    /**
     * El decodificador devuelve un token con los roles que la propia petición pidió, codificados en
     * el valor del bearer separados por tildes.
     *
     * <p>Es un rodeo, pero es el único que hace pasar la petición por la cadena de filtros de
     * verdad: {@code BearerTokenAuthenticationFilter} decodifica, y solo entonces se aplica el
     * {@link KeycloakRoleConverter} que configura {@link SecurityConfig}. Con el post-procesador
     * {@code jwt()} de MockMvc no ocurre: ese construye la autenticación ya hecha y la mete en el
     * contexto, de modo que el converter de la aplicación no llega a ejecutarse nunca y el claim
     * {@code resource_access} que se le ponga al token no lo lee nadie.
     */
    private void elDecodificadorDevuelveLosRolesQuePideLaPeticion() {
        when(jwtDecoder.decode(anyString())).thenAnswer(invocacion -> {
            String valor = invocacion.getArgument(0, String.class);
            String[] roles = valor.isEmpty() ? new String[0] : valor.split("~");

            return tokenCon(resourceAccessWith(roles));
        });
    }

    /**
     * Un token con esos roles y nada más, que atraviesa la cadena de filtros y, con ella, la
     * expansión del administrador.
     */
    private static RequestPostProcessor conRoles(String... roles) {
        return request -> {
            // La tilde separa porque el resolvedor de bearer de Spring solo admite el alfabeto
            // [a-zA-Z0-9-._~+/] en el valor del token: una coma le hace responder 401 antes de
            // llegar a decodificar nada.
            request.addHeader("Authorization", "Bearer " + String.join("~", roles));

            return request;
        };
    }

    /** Los roles que el realm asigna a un grupo, leídos del archivo que se importa en Keycloak. */
    private static RequestPostProcessor comoElGrupo(String grupo) {
        return conRoles(RealmFixture.rolesDelGrupo(grupo).toArray(String[]::new));
    }

    /**
     * La autorización dejó pasar la petición.
     *
     * <p>No se exige un código concreto a propósito. Lo que se prueba aquí es la autorización, no lo
     * que el servicio conteste: la mayoría de estas rutas apuntan a identificadores que no existen y
     * responden 404, y eso ya demuestra que la petición llegó al dominio. Lo que sí se descarta es
     * un 5xx, para que un error interno no se cuele haciéndose pasar por acceso concedido.
     */
    private void autorizado(RequestBuilder peticion) throws Exception {
        int estado = mockMvc.perform(peticion).andReturn().getResponse().getStatus();

        assertThat(estado)
                .describedAs("La autoridad exigida por el endpoint deberia bastar")
                .isNotIn(401, 403)
                .isLessThan(500);
    }

    private void prohibido(RequestBuilder peticion) throws Exception {
        mockMvc.perform(peticion).andExpect(status().isForbidden());
    }

    @Nested
    @DisplayName("La escalera de usuarios")
    class LaEscaleraDeUsuarios {

        @Test
        @DisplayName("el administrador da de alta representantes de cliente")
        void elAdministradorAltaRepresentantes() throws Exception {
            autorizado(post("/v1/api/persons/supervisors")
                    .with(comoElGrupo("admins"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(ALTA_VALIDA));
        }

        @Test
        @DisplayName("pero NO da de alta ingenieros ni administradores")
        void elAdministradorNoAltaGenteDeLaCasa() throws Exception {
            // Es el escalon entero. El grupo admins trae admin.full, que expande a las diecisiete
            // autoridades de recurso: si super.person.write estuviera entre ellas, esto pasaria.
            for (String ruta : new String[] {"/v1/api/persons/engineers", "/v1/api/persons/admins"}) {
                prohibido(post(ruta)
                        .with(comoElGrupo("admins"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ALTA_VALIDA));
            }
        }

        @Test
        @DisplayName("el super usuario si da de alta ingenieros y administradores")
        void elSuperUsuarioAltaGenteDeLaCasa() throws Exception {
            for (String ruta : new String[] {"/v1/api/persons/engineers", "/v1/api/persons/admins"}) {
                autorizado(post(ruta)
                        .with(conRoles(ApiAuthority.SUPER_ADMIN_FULL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ALTA_VALIDA));
            }
        }

        @Test
        @DisplayName("el administrador NO valida ni aplica una carga de datos: es del escalon de arriba (2026-11-07)")
        void elAdministradorNoCarga() throws Exception {
            prohibido(multipart("/v1/api/data-loads/validation").with(comoElGrupo("admins")));
            prohibido(multipart("/v1/api/data-loads").with(comoElGrupo("admins")));
        }

        @Test
        @DisplayName("el super usuario si valida y aplica una carga de datos")
        void elSuperUsuarioCarga() throws Exception {
            autorizado(multipart("/v1/api/data-loads/validation").with(conRoles(ApiAuthority.SUPER_ADMIN_FULL)));
            autorizado(multipart("/v1/api/data-loads").with(conRoles(ApiAuthority.SUPER_ADMIN_FULL)));
        }

        @Test
        @DisplayName("el administrador edita y retira a un representante de cliente")
        void elAdministradorTocaAlRepresentante() throws Exception {
            // El doble devuelve un SUPERVISOR, de modo que basta person.write.
            autorizado(delete("/v1/api/persons/" + ID).with(comoElGrupo("admins")));
            autorizado(patch("/v1/api/persons/" + ID + "/reactivation").with(comoElGrupo("admins")));
        }

        @Test
        @DisplayName("pero NO puede tocar a un ingeniero, aunque la ruta sea la misma")
        void elAdministradorNoTocaAlIngeniero() throws Exception {
            // La ruta no dice de que tipo es: lo dice la fila. Es justamente el caso que una
            // autoridad literal en la anotacion no puede distinguir.
            when(personServicePort.findById(any())).thenReturn(personaDeTipo(PersonType.ENGINEER));

            prohibido(delete("/v1/api/persons/" + ID).with(comoElGrupo("admins")));
            prohibido(patch("/v1/api/persons/" + ID + "/reactivation").with(comoElGrupo("admins")));
            prohibido(put("/v1/api/persons/" + ID)
                    .with(comoElGrupo("admins"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(EDICION_VALIDA));
        }

        @Test
        @DisplayName("ni tocar sus correos ni sus telefonos, que cuelgan de la misma persona")
        void elAdministradorNoTocaLosContactosDelIngeniero() throws Exception {
            // Los sub-recursos llevan la persona en la ruta, asi que la escalera les aplica igual.
            // Sin esto quedaria una puerta trasera para editar a alguien que no se puede editar.
            when(personServicePort.findById(any())).thenReturn(personaDeTipo(PersonType.ENGINEER));

            prohibido(delete("/v1/api/persons/" + ID + "/emails/" + ID).with(comoElGrupo("admins")));
            prohibido(delete("/v1/api/persons/" + ID + "/phones/" + ID).with(comoElGrupo("admins")));
        }

        @Test
        @DisplayName("ni restablecer su contraseña, que es tomar su cuenta (2026-10-17)")
        void elAdministradorNoRestableceLaContrasenaDelIngeniero() throws Exception {
            // Poner una contraseña temporal es entrar como esa persona: si la escalera no aplicara
            // aquí, un administrador tomaría la cuenta de un ingeniero por la puerta de al lado.
            when(personServicePort.findById(any())).thenReturn(personaDeTipo(PersonType.ENGINEER));

            prohibido(patch("/v1/api/persons/" + ID + "/password").with(comoElGrupo("admins")));
        }

        @Test
        @DisplayName("ni darle acceso a un ingeniero sin cuenta, que es crearle la cuenta (2026-11-02)")
        void elAdministradorNoDaAccesoAlIngeniero() throws Exception {
            when(personServicePort.findById(any())).thenReturn(personaDeTipo(PersonType.ENGINEER));

            prohibido(post("/v1/api/persons/" + ID + "/account")
                    .with(comoElGrupo("admins"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"nombreUsuario\":\"ada\"}"));
        }

        @Test
        @DisplayName("a un supervisor sin cuenta sí, que es de su escalón")
        void elAdministradorDaAccesoAlSupervisor() throws Exception {
            when(personServicePort.findById(any())).thenReturn(personaDeTipo(PersonType.SUPERVISOR));

            autorizado(post("/v1/api/persons/" + ID + "/account")
                    .with(comoElGrupo("admins"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"nombreUsuario\":\"ada\"}"));
        }

        @Test
        @DisplayName("la de un representante sí, que es de su escalón")
        void elAdministradorRestableceLaDelRepresentante() throws Exception {
            when(personServicePort.findById(any())).thenReturn(personaDeTipo(PersonType.SUPERVISOR));

            autorizado(patch("/v1/api/persons/" + ID + "/password").with(comoElGrupo("admins")));
        }

        @Test
        @DisplayName("el administrador NO puede convertir a un representante en administrador")
        void elAdministradorNoPromueve() throws Exception {
            // El agujero que esta prueba cierra. La escalera mira el tipo que la persona TIENE, y la
            // edicion puede cambiarselo en la misma peticion: con person.write se podia tomar a un
            // representante y dejarlo ADMIN, que es justo lo que POST /persons/admins exige
            // super.person.write para hacer. El escalon de arriba dejaba de significar nada por la
            // puerta de al lado.
            //
            // Y desde el 2026-10-04 no es solo un escalon saltado: el alcance de lectura se decide
            // por el tipo de la persona, de modo que cambiarselo a un usuario del grupo clients le
            // quita el filtro por dueno sin tocarle ni un rol de Keycloak.
            prohibido(put("/v1/api/persons/" + ID)
                    .with(comoElGrupo("admins"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(PROMOCION_A_ADMIN));
        }

        @Test
        @DisplayName("ni en super usuario, que es el caso que mas importa")
        void elAdministradorNoPromueveASuperUsuario() throws Exception {
            prohibido(put("/v1/api/persons/" + ID)
                    .with(comoElGrupo("admins"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(PROMOCION_A_SUPER_ADMIN));
        }

        @Test
        @DisplayName("el super usuario si promueve")
        void elSuperUsuarioPromueve() throws Exception {
            autorizado(put("/v1/api/persons/" + ID)
                    .with(conRoles(ApiAuthority.SUPER_ADMIN_FULL))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(PROMOCION_A_ADMIN));
        }

        @Test
        @DisplayName("y editar a un representante sin cambiarle el tipo sigue bastando con person.write")
        void editarSinPromoverSigueBastando() throws Exception {
            // Lo que no debe pasar es que cerrar el agujero deje al administrador sin poder editar a
            // quien si le toca.
            autorizado(put("/v1/api/persons/" + ID)
                    .with(comoElGrupo("admins"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(EDICION_DE_REPRESENTANTE));
        }

        @Test
        @DisplayName("el super usuario si puede tocar a un ingeniero")
        void elSuperUsuarioTocaAlIngeniero() throws Exception {
            when(personServicePort.findById(any())).thenReturn(personaDeTipo(PersonType.ENGINEER));

            autorizado(delete("/v1/api/persons/" + ID).with(conRoles(ApiAuthority.SUPER_ADMIN_FULL)));
            autorizado(patch("/v1/api/persons/" + ID + "/reactivation")
                    .with(conRoles(ApiAuthority.SUPER_ADMIN_FULL)));
        }
    }

    @Test
    @DisplayName("sin token, un endpoint protegido responde 401")
    void withoutTokenReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/v1/api/persons")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("con un token sin el permiso exigido, responde 403")
    void withoutRequiredRoleReturnsForbidden() throws Exception {
        mockMvc.perform(get("/v1/api/persons").with(conRoles("client.read"))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("con admin.full, el endpoint responde 200")
    void withAdminFullReturnsOk() throws Exception {
        mockMvc.perform(get("/v1/api/persons").with(conRoles(ApiAuthority.ADMIN_FULL)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("una autenticacion que no nace de la cadena de filtros la cubre la jerarquia")
    void laJerarquiaCubreLoQueElConverterNoAlcanza() throws Exception {
        // Aqui las autoridades se fijan a mano, saltandose el converter: es la situacion que motiva
        // el bean RoleHierarchy de SecurityConfig. Sin el, un administrador autenticado por
        // cualquier otra via llegaria a @PreAuthorize con admin.full crudo y recibiria 403.
        mockMvc.perform(get("/v1/api/persons")
                        .with(jwt().authorities(new SimpleGrantedAuthority(ApiAuthority.ADMIN_FULL))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("los roles de otro client del realm no otorgan permiso")
    void rolesFromAnotherClientAreIgnored() throws Exception {
        Map<String, Object> deOtroClient = Map.of("otro-client", Map.of("roles", List.of("admin.full")));
        when(jwtDecoder.decode(anyString())).thenReturn(tokenCon(deOtroClient));

        mockMvc.perform(get("/v1/api/persons").header("Authorization", "Bearer da-igual"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("la documentacion del API es publica")
    void apiDocsArePublic() throws Exception {
        mockMvc.perform(get("/v3/api-docs/person")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("el endpoint de salud es publico, para que el contenedor pueda consultarlo")
    void healthEndpointIsPublic() throws Exception {
        // Lo que importa aqui es que la seguridad no lo bloquee. El estado que reporte depende del
        // entorno: mientras hubo RabbitMQ -hasta el 2026-10-17-, en pruebas respondia 503 con toda
        // razon, porque no habia broker. Que distinga
        // entre "el proceso vive" y "sus dependencias responden" es justamente el motivo de usar
        // Actuator en vez de una comprobacion de puerto abierto.
        int status = mockMvc.perform(get("/actuator/health")).andReturn().getResponse().getStatus();

        assertThat(status)
                .describedAs("El endpoint de salud no debe exigir autenticacion")
                .isNotIn(401, 403);
    }

    /**
     * Red de seguridad de la propia clase.
     *
     * <p>{@link #autorizado} da por buena cualquier respuesta que no sea 401 ni 403, de modo que una
     * ruta mal escrita respondería 404 o 405 y pasaría por acceso concedido sin conceder nada. Esta
     * prueba recorre todas las rutas que la clase usa y exige que, con un rol que no otorga nada,
     * respondan 403: solo puede hacerlo un handler que existe y está protegido.
     */
    @Nested
    @DisplayName("las rutas que esta clase usa existen y estan protegidas")
    class LasRutasExisten {

        @ParameterizedTest(name = "{0} {1}")
        @CsvSource({
            "GET, /v1/api/persons",
            "GET, /v1/api/work-orders/approval-start",
            "GET, /v1/api/countries",
            "GET, /v1/api/clients",
            "GET, /v1/api/brands",
            "GET, /v1/api/client-equipments",
            "GET, /v1/api/client-equipments/overview",
            "GET, /v1/api/client-equipments/summary",
            "GET, /v1/api/headquarters/summary",
            "GET, /v1/api/protocols/by-type",
            "GET, /v1/api/reference-standards",
            "GET, /v1/api/service-areas/" + ID,
            "DELETE, /v1/api/countries/" + ID,
            "DELETE, /v1/api/cities/" + ID,
            "DELETE, /v1/api/persons/" + ID,
            "PATCH, /v1/api/persons/" + ID + "/reactivation",
            "DELETE, /v1/api/persons/" + ID + "/emails/" + ID,
            "DELETE, /v1/api/persons/" + ID + "/phones/" + ID,
            "DELETE, /v1/api/clients/" + ID,
            "DELETE, /v1/api/clients/" + ID + "/emails/" + ID,
            "DELETE, /v1/api/clients/" + ID + "/phones/" + ID,
            "DELETE, /v1/api/clients/" + ID + "/supervisors/" + ID,
            "DELETE, /v1/api/headquarters/" + ID,
            "DELETE, /v1/api/service-areas/" + ID,
            "DELETE, /v1/api/brands/" + ID,
            "DELETE, /v1/api/manufacturers/" + ID,
            "DELETE, /v1/api/models/" + ID,
            "DELETE, /v1/api/equipment-types/" + ID,
            "DELETE, /v1/api/equipments/" + ID,
            "DELETE, /v1/api/client-equipments/" + ID,
            "PATCH, /v1/api/client-equipments/" + ID + "/service-area/" + ID,
            // La foto del equipo, del 2026-11-08 (V58). Su PATCH lleva un archivo: por lo mismo que la
            // asignacion de abajo, no esta.
            "DELETE, /v1/api/client-equipments/" + ID + "/photo",
            // Lo que otras empresas le hicieron a un equipo (V61).
            "GET, /v1/api/client-equipments/" + ID + "/external-interventions",
            "DELETE, /v1/api/client-equipments/" + ID + "/external-interventions/" + ID,
            // Los protocolos, del 2026-10-10: el catalogo y su asignacion a un tipo.
            "GET, /v1/api/protocols",
            "DELETE, /v1/api/protocols/" + ID,
            // El PATCH de la asignacion no esta, y no por olvido: lleva cuerpo, y sin el Spring responde
            // 400 al validarlo ANTES de evaluar @PreAuthorize, asi que aqui no se veria el 403. Es la
            // razon de que ninguna escritura con cuerpo este en esta lista.
            "GET, /v1/api/equipment-types/" + ID + "/protocols",
            "GET, /v1/api/equipment-types/" + ID + "/calibration-template",
            "GET, /v1/api/equipment-types/" + ID + "/calibration-template/reference-standards",
            // Las calibraciones compartidas, de V75.
            "GET, /v1/api/calibration-templates",
            "GET, /v1/api/calibration-templates/equipment-types",
            "GET, /v1/api/calibration-templates/" + ID,
            "DELETE, /v1/api/calibration-templates/" + ID,
            "GET, /v1/api/calibration-templates/" + ID + "/reference-standards"
        })
        @DisplayName("responde 403 a un rol que no otorga nada")
        void laRutaExisteYPide(String verbo, String ruta) throws Exception {
            MockHttpServletRequestBuilder peticion =
                    switch (verbo) {
                        case "GET" -> get(ruta);
                        case "DELETE" -> delete(ruta);
                        case "PATCH" -> patch(ruta);
                        default -> throw new IllegalArgumentException("Verbo no contemplado: " + verbo);
                    };

            prohibido(peticion.with(conRoles("rol.inventado")));
        }
    }

    /**
     * La expansión del administrador vista desde HTTP, con el token pasando por el converter.
     *
     * <p>Un solo rol en el token y acceso a todos los recursos: eso es lo que hace que las ochenta y
     * tres anotaciones puedan nombrar solo su recurso sin dejar fuera al administrador.
     */
    @Nested
    @DisplayName("la expansion del administrador")
    class ExpansionDelAdministrador {

        @ParameterizedTest
        @ValueSource(strings = {"admin.full", "super.admin.full"})
        @DisplayName("abre un endpoint de lectura de cada recurso")
        void abreLasLecturasDeTodosLosRecursos(String rolDeAdministrador) throws Exception {
            autorizado(get("/v1/api/persons").with(conRoles(rolDeAdministrador)));
            autorizado(get("/v1/api/countries").with(conRoles(rolDeAdministrador)));
            autorizado(get("/v1/api/clients").with(conRoles(rolDeAdministrador)));
            autorizado(get("/v1/api/service-areas/" + ID).with(conRoles(rolDeAdministrador)));
            autorizado(get("/v1/api/brands").with(conRoles(rolDeAdministrador)));
        }

        @ParameterizedTest
        @ValueSource(strings = {"admin.full", "super.admin.full"})
        @DisplayName("abre tambien las autoridades que no tiene ningun grupo del realm")
        void abreLasAutoridadesQueNadieMasTiene(String rolDeAdministrador) throws Exception {
            // client.delete no lo lleva ningun grupo salvo administradores: si la expansion se lo
            // saltara, nadie en el sistema podria dar de baja a un cliente. (engineer.assign era el
            // otro caso, hasta que salio con los encargados en V53.)
            autorizado(delete("/v1/api/clients/" + ID).with(conRoles(rolDeAdministrador)));
            autorizado(patch("/v1/api/client-equipments/" + ID + "/service-area/" + ID)
                    .with(conRoles(rolDeAdministrador)));
        }

        @Test
        @DisplayName("super.admin.full a solas recorre la cadena entera hasta los recursos")
        void superAdminSolo() throws Exception {
            // La cadena es super.admin.full -> admin.full -> los diecisiete. Si se rompiera el primer
            // eslabon, solo lo delataria un token que traiga super.admin.full y nada mas.
            autorizado(get("/v1/api/clients").with(conRoles("super.admin.full")));
        }

        @Test
        @DisplayName("un rol desconocido junto a admin.full no impide la expansion")
        void elRolDesconocidoNoEstorba() throws Exception {
            autorizado(get("/v1/api/clients").with(conRoles("rol.inventado", "admin.full")));
        }

        @ParameterizedTest
        @ValueSource(strings = {"admin.fullish", "super.admin", "ADMIN.FULL", "admin.ful"})
        @DisplayName("un rol que solo se parece a admin.full no abre nada")
        void elParecidoNoAbreNada(String casiAdmin) throws Exception {
            prohibido(get("/v1/api/clients").with(conRoles(casiAdmin)));
        }

        @Test
        @DisplayName("tener las diecisiete autoridades no concede admin.full")
        void laExpansionNoVaAlReves() throws Exception {
            // No hay endpoint que exija admin.full, asi que lo unico observable por HTTP es que
            // tenerlas todas no abre nada mas de lo que cada una abre. La direccion contraria de la
            // implicacion se comprueba en ApiAuthorityTest y en SecurityConfigRoleHierarchyTest.
            String[] todas = ApiAuthority.RESOURCE_AUTHORITIES.toArray(String[]::new);

            autorizado(get("/v1/api/clients").with(conRoles(todas)));
            prohibido(get("/v1/api/clients").with(conRoles("rol.inventado")));
        }
    }

    /**
     * El rol equivocado, que es donde estaba el agujero que este modelo cierra.
     *
     * <p>Las ochenta y tres anotaciones se pusieron con un script por número de línea. Un desfase de
     * una línea deja una escritura protegida por la autoridad de lectura y nada lo delata: el
     * endpoint sigue respondiendo, solo que a quien no debería.
     */
    @Nested
    @DisplayName("la autoridad de lectura no abre las escrituras")
    class LecturaNoAbreEscritura {

        @ParameterizedTest(name = "{0} con {1}")
        @CsvSource({
            "/v1/api/countries/" + ID + ", location.read",
            "/v1/api/cities/" + ID + ", location.read",
            "/v1/api/persons/" + ID + ", person.read",
            "/v1/api/persons/" + ID + "/emails/" + ID + ", person.read",
            "/v1/api/persons/" + ID + "/phones/" + ID + ", person.read",
            "/v1/api/clients/" + ID + ", client.read",
            "/v1/api/clients/" + ID + "/emails/" + ID + ", client.read",
            "/v1/api/headquarters/" + ID + ", client.read",
            "/v1/api/service-areas/" + ID + ", service-area.read",
            "/v1/api/brands/" + ID + ", equipment.read",
            "/v1/api/manufacturers/" + ID + ", equipment.read",
            "/v1/api/models/" + ID + ", equipment.read",
            "/v1/api/equipment-types/" + ID + ", equipment.read",
            "/v1/api/equipments/" + ID + ", equipment.read",
            "/v1/api/client-equipments/" + ID + ", equipment.read",
            "/v1/api/protocols/" + ID + ", equipment.read",
            "/v1/api/reference-standards/" + ID + ", equipment.read"
        })
        @DisplayName("un DELETE con solo la autoridad de lectura de su propio recurso responde 403")
        void elDeleteConSoloLecturaResponde403(String ruta, String autoridadDeLectura) throws Exception {
            prohibido(delete(ruta).with(conRoles(autoridadDeLectura)));
        }
    }

    /**
     * Las calibraciones del catálogo (V70; compartidas desde V75): leerlas es de lectura y escribirlas, de escritura,
     * una autoridad por operación. Las escrituras llevan cuerpo, y por eso no caben en la lista de rutas de arriba:
     * aquí se manda uno válido, porque la validación del cuerpo se resuelve antes que {@code @PreAuthorize} y uno
     * inválido taparía el 403. Ninguna escritura llega a guardar nada: la calibración {@code ID} no existe y la
     * unidad del cuerpo tampoco.
     */
    @Nested
    @DisplayName("las calibraciones del catalogo")
    class PlantillaDeCalibracion {

        private static final String RAIZ = "/v1/api/calibration-templates";
        private static final String UNA = RAIZ + "/" + ID;
        private static final String DEL_TIPO = "/v1/api/equipment-types/" + ID + "/calibration-template";
        private static final String PARAMETROS = "[{\"nombre\": \"Masa\", \"idUnidad\": \"" + ID + "\","
                + " \"pruebas\": [{\"forma\": \"EXACTITUD\", \"puntos\": [{\"valor\": 1, \"emp\": 1}]}]}]";
        private static final String CREAR = "{\"nombre\": \"Bascula\", \"familia\": \"BALANZAS\","
                + " \"metodo\": \"M\", \"parametros\": " + PARAMETROS + "}";
        private static final String DECLARAR = "{\"nombre\": \"Bascula\", \"metodo\": \"M\", \"parametros\": "
                + PARAMETROS + "}";

        /** Las lecturas que exigen {@code equipment.read}. */
        private List<MockHttpServletRequestBuilder> lecturas() {
            return List.of(get(RAIZ), get(UNA), get(UNA + "/reference-standards"), get(DEL_TIPO),
                    get(DEL_TIPO + "/reference-standards"));
        }

        /** Las escrituras —y la lista de tipos para asociar— que exigen {@code equipment.write}. */
        private List<MockHttpServletRequestBuilder> escrituras() {
            return List.of(
                    post(RAIZ).contentType(MediaType.APPLICATION_JSON).content(CREAR),
                    patch(UNA).contentType(MediaType.APPLICATION_JSON).content(DECLARAR),
                    delete(UNA),
                    post(UNA + "/copies").contentType(MediaType.APPLICATION_JSON).content("{\"nombre\": \"Copia\"}"),
                    patch(UNA + "/equipment-types").contentType(MediaType.APPLICATION_JSON).content("{\"tipos\": []}"),
                    patch(UNA + "/parameters/" + ID + "/reference-standards").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"patrones\": []}"),
                    get(RAIZ + "/equipment-types"));
        }

        @Test
        @DisplayName("equipment.read las lee pero no las escribe")
        void lecturaNoEscribe() throws Exception {
            for (MockHttpServletRequestBuilder peticion : lecturas()) {
                autorizado(peticion.with(conRoles("equipment.read")));
            }
            for (MockHttpServletRequestBuilder peticion : escrituras()) {
                prohibido(peticion.with(conRoles("equipment.read")));
            }
        }

        @Test
        @DisplayName("equipment.write las escribe pero no las lee")
        void escrituraNoLee() throws Exception {
            for (MockHttpServletRequestBuilder peticion : escrituras()) {
                autorizado(peticion.with(conRoles("equipment.write")));
            }
            for (MockHttpServletRequestBuilder peticion : lecturas()) {
                prohibido(peticion.with(conRoles("equipment.write")));
            }
        }

        @Test
        @DisplayName("la lista de tipos para asociar exige equipment.write aunque sea una lectura: cuenta borradores de"
                + " todos los clientes")
        void tiposParaAsociar() throws Exception {
            prohibido(get(RAIZ + "/equipment-types").with(conRoles("equipment.read")));
            prohibido(get(RAIZ + "/equipment-types").with(comoElGrupo("clients")));
            autorizado(get(RAIZ + "/equipment-types").with(conRoles("equipment.write")));
        }

        @Test
        @DisplayName("la autoridad de otro modulo no abre ninguna")
        void otroModulo() throws Exception {
            for (MockHttpServletRequestBuilder peticion : lecturas()) {
                prohibido(peticion.with(conRoles("client.read")));
            }
            for (MockHttpServletRequestBuilder peticion : escrituras()) {
                prohibido(peticion.with(conRoles("client.write")));
            }
        }
    }

    /** Las incertidumbres del certificado de un patrón (V70): declararlas es escribir en el catálogo de equipos. */
    @Nested
    @DisplayName("las incertidumbres de un equipo patron")
    class IncertidumbresDelPatron {

        private static final String RUTA = "/v1/api/reference-standards/" + ID + "/uncertainties";
        private static final String VACIAS = "{\"incertidumbres\": []}";

        @Test
        @DisplayName("equipment.write las declara")
        void escribe() throws Exception {
            autorizado(patch(RUTA).with(conRoles("equipment.write")).contentType(MediaType.APPLICATION_JSON)
                    .content(VACIAS));
        }

        @Test
        @DisplayName("equipment.read no las declara, ni la autoridad de otro modulo")
        void lecturaNoEscribe() throws Exception {
            prohibido(patch(RUTA).with(conRoles("equipment.read")).contentType(MediaType.APPLICATION_JSON)
                    .content(VACIAS));
            prohibido(patch(RUTA).with(conRoles("client.write")).contentType(MediaType.APPLICATION_JSON)
                    .content(VACIAS));
        }
    }

    /**
     * Las rutas de calibración (V70; las de las calibraciones compartidas desde V75), con los roles tal como el realm
     * los asigna a cada grupo y no con la autoridad suelta: lo que se prueba aquí es quién entra de verdad. Leer es de
     * lectura —también la cuenta de un cliente— y escribir es de escritura, como la lista de tipos para asociar.
     */
    @Nested
    @DisplayName("las rutas de calibracion segun el grupo del realm")
    class CalibracionPorGrupo {

        private static final String RAIZ = "/v1/api/calibration-templates";
        private static final String UNA = RAIZ + "/" + ID;
        private static final String PLANTILLA = "/v1/api/equipment-types/" + ID + "/calibration-template";
        private static final String PATRONES = PLANTILLA + "/reference-standards";
        private static final String PARAMETRO = UNA + "/parameters/" + ID + "/reference-standards";
        private static final String INCERTIDUMBRES = "/v1/api/reference-standards/" + ID + "/uncertainties";
        private static final String DECLARAR = "{\"nombre\": \"Bascula\", \"metodo\": \"M\", \"parametros\":"
                + " [{\"nombre\": \"Masa\", \"idUnidad\": \"" + ID + "\", \"pruebas\": [{\"forma\": \"EXACTITUD\","
                + " \"puntos\": [{\"valor\": 1, \"emp\": 1}]}]}]}";
        /** Crear y duplicar también son escrituras: se mandan con un cuerpo válido para que no tape el 403. */
        private static final String CREAR = "{\"nombre\": \"Bascula\", \"familia\": \"BALANZAS\", \"metodo\": \"M\","
                + " \"parametros\": [{\"nombre\": \"Masa\", \"idUnidad\": \"" + ID + "\", \"pruebas\":"
                + " [{\"forma\": \"EXACTITUD\", \"puntos\": [{\"valor\": 1, \"emp\": 1}]}]}]}";

        private List<RequestBuilder> lecturas(RequestPostProcessor quien) {
            return List.of(get(PLANTILLA).with(quien), get(PATRONES).with(quien), get(RAIZ).with(quien),
                    get(UNA).with(quien), get(UNA + "/reference-standards").with(quien));
        }

        private List<RequestBuilder> escrituras(RequestPostProcessor quien) {
            return List.of(
                    post(RAIZ).with(quien).contentType(MediaType.APPLICATION_JSON).content(CREAR),
                    patch(UNA).with(quien).contentType(MediaType.APPLICATION_JSON).content(DECLARAR),
                    delete(UNA).with(quien),
                    post(UNA + "/copies").with(quien).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nombre\": \"Copia\"}"),
                    patch(UNA + "/equipment-types").with(quien).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"tipos\": []}"),
                    get(RAIZ + "/equipment-types").with(quien),
                    patch(PARAMETRO).with(quien).contentType(MediaType.APPLICATION_JSON).content("{\"patrones\": []}"),
                    patch(INCERTIDUMBRES).with(quien).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"incertidumbres\": []}"));
        }

        @ParameterizedTest(name = "{0} lee y escribe todas")
        @ValueSource(strings = {"admins", "engineers"})
        @DisplayName("administradores e ingenieros leen y escriben")
        void quienAdministraElCatalogo(String grupo) throws Exception {
            for (RequestBuilder peticion : lecturas(comoElGrupo(grupo))) {
                autorizado(peticion);
            }
            for (RequestBuilder peticion : escrituras(comoElGrupo(grupo))) {
                autorizado(peticion);
            }
        }

        @Test
        @DisplayName("la cuenta de un cliente lee las lecturas y no escribe ninguna, ni ve la lista de tipos para"
                + " asociar")
        void clienteSoloLee() throws Exception {
            for (RequestBuilder peticion : lecturas(comoElGrupo("clients"))) {
                autorizado(peticion);
            }
            for (RequestBuilder peticion : escrituras(comoElGrupo("clients"))) {
                prohibido(peticion);
            }
        }

        @Test
        @DisplayName("el super usuario entra en todas")
        void superUsuario() throws Exception {
            for (RequestBuilder peticion : lecturas(conRoles(ApiAuthority.SUPER_ADMIN_FULL))) {
                autorizado(peticion);
            }
            for (RequestBuilder peticion : escrituras(conRoles(ApiAuthority.SUPER_ADMIN_FULL))) {
                autorizado(peticion);
            }
        }

        @Test
        @DisplayName("sin token ninguna entra")
        void sinToken() throws Exception {
            for (RequestBuilder peticion : List.of(
                    get(PLANTILLA), get(PATRONES), get(RAIZ), get(UNA), get(RAIZ + "/equipment-types"),
                    patch(UNA).contentType(MediaType.APPLICATION_JSON).content(DECLARAR),
                    delete(UNA),
                    patch(PARAMETRO).contentType(MediaType.APPLICATION_JSON).content("{\"patrones\": []}"),
                    patch(INCERTIDUMBRES).contentType(MediaType.APPLICATION_JSON).content("{\"incertidumbres\": []}"))) {
                mockMvc.perform(peticion).andExpect(status().isUnauthorized());
            }
        }
    }

    /**
     * Los patrones de la orden por tipo (V60), que desde el 2026-12-11 traen los parámetros de calibración de cada
     * tipo: leerlos es {@code work-order.read} —también la cuenta de un cliente, que la sigue el filtrado por dueño— y
     * fijarlos {@code work-order.write}. Con los roles tal como el realm los asigna a cada grupo; el PATCH lleva un
     * cuerpo válido, porque la validación del cuerpo se resuelve antes que {@code @PreAuthorize}.
     */
    @Nested
    @DisplayName("los patrones de la orden segun el grupo del realm")
    class PatronesDeLaOrdenPorGrupo {

        private static final String LISTA = "/v1/api/work-orders/" + ID + "/reference-standards";
        private static final String DEL_TIPO = "/v1/api/work-orders/" + ID + "/equipment-types/" + ID
                + "/reference-standards";

        private RequestBuilder fijar(RequestPostProcessor quien) {
            return patch(DEL_TIPO).with(quien).contentType(MediaType.APPLICATION_JSON).content("{\"patrones\": []}");
        }

        @ParameterizedTest(name = "{0} los lee y los fija")
        @ValueSource(strings = {"admins", "engineers"})
        @DisplayName("administradores e ingenieros los leen y los fijan")
        void quienArmaLaOrden(String grupo) throws Exception {
            autorizado(get(LISTA).with(comoElGrupo(grupo)));
            autorizado(fijar(comoElGrupo(grupo)));
        }

        @Test
        @DisplayName("la cuenta de un cliente los lee y no los fija")
        void clienteSoloLee() throws Exception {
            autorizado(get(LISTA).with(comoElGrupo("clients")));
            prohibido(fijar(comoElGrupo("clients")));
        }

        @Test
        @DisplayName("el super usuario los lee y los fija")
        void superUsuario() throws Exception {
            autorizado(get(LISTA).with(conRoles(ApiAuthority.SUPER_ADMIN_FULL)));
            autorizado(fijar(conRoles(ApiAuthority.SUPER_ADMIN_FULL)));
        }

        @Test
        @DisplayName("work-order.read no los fija y una autoridad ajena no los lee; sin token, ninguna")
        void laAutoridadDeCadaUna() throws Exception {
            prohibido(fijar(conRoles("work-order.read")));
            prohibido(get(LISTA).with(conRoles("equipment.read")));
            mockMvc.perform(get(LISTA)).andExpect(status().isUnauthorized());
            mockMvc.perform(patch(DEL_TIPO).contentType(MediaType.APPLICATION_JSON).content("{\"patrones\": []}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    /**
     * La firma de quien recibe, desde la ficha de la orden (2026-12-15): la da quien lleva la tableta —el ingeniero o
     * el administrador— y no la cuenta del cliente, aunque quien firma sea su supervisor: él aprueba con su propia
     * ruta. El cuerpo es válido y con la lista de la orden, para que la validación no tape el 403.
     */
    @Nested
    @DisplayName("la firma del recibido desde la orden segun el grupo del realm")
    class FirmaDelRecibidoPorGrupo {

        private static final String RUTA = "/v1/api/reports/" + ID + "/receipt-signature";

        private RequestBuilder firmar(RequestPostProcessor quien, String alcance) {
            return patch(RUTA).with(quien).contentType(MediaType.APPLICATION_JSON).content(
                    "{\"nombre\":\"Ana Perez\",\"imagen\":\"data:image/png;base64,iVBORw0KGgo=\",\"alcance\":\""
                            + alcance + "\",\"idsReportes\":[\"" + ID + "\"]}");
        }

        @ParameterizedTest(name = "{0} firma un reporte, un area y la orden")
        @ValueSource(strings = {"admins", "engineers"})
        @DisplayName("administradores e ingenieros firman el recibido en los tres alcances")
        void quienLlevaLaTableta(String grupo) throws Exception {
            for (String alcance : new String[] {"REPORTE", "AREA", "ORDEN"}) {
                autorizado(firmar(comoElGrupo(grupo), alcance));
            }
        }

        @Test
        @DisplayName("el super usuario tambien firma")
        void superUsuario() throws Exception {
            autorizado(firmar(conRoles(ApiAuthority.SUPER_ADMIN_FULL), "ORDEN"));
        }

        @Test
        @DisplayName("la cuenta de un cliente no firma el recibido en ningun alcance, aunque lea el reporte")
        void elClienteNoFirma() throws Exception {
            for (String alcance : new String[] {"REPORTE", "AREA", "ORDEN"}) {
                prohibido(firmar(comoElGrupo("clients"), alcance));
            }
            prohibido(firmar(conRoles("report.read"), "ORDEN"));
            mockMvc.perform(patch(RUTA).contentType(MediaType.APPLICATION_JSON).content(
                            "{\"nombre\":\"Ana Perez\",\"imagen\":\"data:image/png;base64,iVBORw0KGgo=\"}"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("la ruta de quien recibe en el borrador ya no existe, para nadie")
        void sinRutaDeEntrega() throws Exception {
            int estado = mockMvc.perform(patch("/v1/api/reports/" + ID + "/handover")
                            .with(comoElGrupo("admins"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nombre\":\"Ana Perez\"}"))
                    .andReturn().getResponse().getStatus();

            assertThat(estado).as("PATCH /handover salió del API el 2026-12-15").isIn(404, 405);
        }
    }

    /**
     * La calibración de un reporte (lote 2, 2026-12-10): leerla es {@code report.read} y escribirla {@code report.write},
     * las mismas dos del reporte. Las escrituras llevan cuerpo, así que aquí se manda uno válido: la validación del
     * cuerpo se resuelve antes que {@code @PreAuthorize} y uno vacío taparía el 403.
     */
    @Nested
    @DisplayName("la calibracion de un reporte")
    class CalibracionDeUnReporte {

        private static final String RUTA = "/v1/api/reports/" + ID + "/calibration";
        private static final String PARAMETRO = RUTA + "/parameters/" + ID;
        private static final String PATRONES = PARAMETRO + "/reference-standards";
        private static final String LECTURAS = "{\"resolucion\": 0.1, \"puntos\": [{\"idPunto\": \"" + ID
                + "\", \"lecturas\": [{\"secuencia\": 1, \"valor\": 1}]}]}";

        private List<RequestBuilder> lecturas(RequestPostProcessor quien) {
            return List.of(get(RUTA).with(quien));
        }

        private List<RequestBuilder> escrituras(RequestPostProcessor quien) {
            return List.of(
                    patch(RUTA + "/conditions").with(quien).contentType(MediaType.APPLICATION_JSON).content("{}"),
                    patch(PARAMETRO).with(quien).contentType(MediaType.APPLICATION_JSON).content(LECTURAS),
                    post(PATRONES).with(quien).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"idEquipoPatron\": \"" + ID + "\"}"),
                    delete(PATRONES + "/" + ID).with(quien));
        }

        @Test
        @DisplayName("report.read la lee y no escribe ninguna de las cuatro escrituras")
        void lecturaNoEscribe() throws Exception {
            for (RequestBuilder peticion : lecturas(conRoles("report.read"))) {
                autorizado(peticion);
            }
            for (RequestBuilder peticion : escrituras(conRoles("report.read"))) {
                prohibido(peticion);
            }
        }

        @Test
        @DisplayName("report.write escribe las cuatro y no la lee: son dos autoridades")
        void escrituraNoLee() throws Exception {
            for (RequestBuilder peticion : escrituras(conRoles("report.write"))) {
                autorizado(peticion);
            }
            for (RequestBuilder peticion : lecturas(conRoles("report.write"))) {
                prohibido(peticion);
            }
        }

        @Test
        @DisplayName("la autoridad de la plantilla del catalogo no abre la calibracion de un reporte")
        void otroModulo() throws Exception {
            for (RequestBuilder peticion : lecturas(conRoles("equipment.read", "equipment.write"))) {
                prohibido(peticion);
            }
            for (RequestBuilder peticion : escrituras(conRoles("equipment.read", "equipment.write"))) {
                prohibido(peticion);
            }
        }

        @ParameterizedTest(name = "{0} lee y escribe")
        @ValueSource(strings = {"admins", "engineers"})
        @DisplayName("administradores e ingenieros leen y escriben")
        void quienCalibra(String grupo) throws Exception {
            for (RequestBuilder peticion : lecturas(comoElGrupo(grupo))) {
                autorizado(peticion);
            }
            for (RequestBuilder peticion : escrituras(comoElGrupo(grupo))) {
                autorizado(peticion);
            }
        }

        @Test
        @DisplayName("la cuenta de un cliente lee la calibracion de su equipo y no escribe en ella")
        void clienteSoloLee() throws Exception {
            for (RequestBuilder peticion : lecturas(comoElGrupo("clients"))) {
                autorizado(peticion);
            }
            for (RequestBuilder peticion : escrituras(comoElGrupo("clients"))) {
                prohibido(peticion);
            }
        }

        @Test
        @DisplayName("sin token ninguna de las cinco entra")
        void sinToken() throws Exception {
            for (RequestBuilder peticion : List.of(
                    get(RUTA),
                    patch(RUTA + "/conditions").contentType(MediaType.APPLICATION_JSON).content("{}"),
                    patch(PARAMETRO).contentType(MediaType.APPLICATION_JSON).content(LECTURAS),
                    post(PATRONES).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"idEquipoPatron\": \"" + ID + "\"}"),
                    delete(PATRONES + "/" + ID))) {
                mockMvc.perform(peticion).andExpect(status().isUnauthorized());
            }
        }
    }

    /**
     * Cruces entre módulos: cada autoridad abre lo suyo y nada de lo ajeno.
     */
    @Nested
    @DisplayName("una autoridad no abre el modulo de al lado")
    class NoHayFugasEntreModulos {

        @Test
        @DisplayName("client.read no abre las personas")
        void clientReadNoAbrePersonas() throws Exception {
            prohibido(get("/v1/api/persons").with(conRoles("client.read")));
        }

        @Test
        @DisplayName("equipment.read no abre los clientes")
        void equipmentReadNoAbreClientes() throws Exception {
            prohibido(get("/v1/api/clients").with(conRoles("equipment.read")));
        }

        @Test
        @DisplayName("person.write no abre los paises, ni para leer ni para escribir")
        void personWriteNoAbrePaises() throws Exception {
            prohibido(get("/v1/api/countries").with(conRoles("person.write")));
            prohibido(delete("/v1/api/countries/" + ID).with(conRoles("person.write")));
        }

        @Test
        @DisplayName("client.read no abre las areas de servicio, que llevan autoridad propia")
        void clientReadNoAbreAreasDeServicio() throws Exception {
            // Las areas cuelgan de la sede, que cuelga del cliente, pero su autoridad es aparte: un
            // cliente puede ver sus areas sin poder ver la ficha de otros clientes.
            prohibido(get("/v1/api/service-areas/" + ID).with(conRoles("client.read")));
        }

        @Test
        @DisplayName("person.write da de alta a un supervisor pero no lo nombra en un cliente")
        void personWriteNoNombraSupervisores() throws Exception {
            // Registrar a la persona y decidir que clientes ve son dos permisos: lo segundo es de quien
            // gobierna al cliente.
            prohibido(delete("/v1/api/clients/" + ID + "/supervisors/" + ID).with(conRoles("person.write")));
        }
    }

    /**
     * Los tres repartos que no son el obvio. Son decisiones deliberadas y, precisamente por eso, lo
     * primero que un refactor uniformiza sin darse cuenta.
     */
    @Nested
    @DisplayName("los repartos que no son el obvio")
    class RepartosDeliberados {

        @Test
        @DisplayName("con client.write se quita un correo del cliente pero no se da de baja al cliente")
        void clientWriteNoDaDeBajaAlCliente() throws Exception {
            autorizado(delete("/v1/api/clients/" + ID + "/emails/" + ID).with(conRoles("client.write")));
            autorizado(delete("/v1/api/clients/" + ID + "/phones/" + ID).with(conRoles("client.write")));
            autorizado(delete("/v1/api/clients/" + ID + "/supervisors/" + ID).with(conRoles("client.write")));

            prohibido(delete("/v1/api/clients/" + ID).with(conRoles("client.write")));
        }

        @Test
        @DisplayName("con client.delete se da de baja al cliente pero no se le tocan los sub-recursos")
        void clientDeleteNoTocaLosSubRecursos() throws Exception {
            autorizado(delete("/v1/api/clients/" + ID).with(conRoles("client.delete")));

            prohibido(delete("/v1/api/clients/" + ID + "/emails/" + ID).with(conRoles("client.delete")));
        }

        @Test
        @DisplayName("con equipment.write se corrige y se da de baja, pero no se vincula ni se traslada")
        void equipmentWriteNoVinculaNiTraslada() throws Exception {
            autorizado(delete("/v1/api/client-equipments/" + ID).with(conRoles("equipment.write")));
            // la foto se pone y se quita con equipment.write: la toma el ingeniero en campo (V58)
            autorizado(delete("/v1/api/client-equipments/" + ID + "/photo").with(conRoles("equipment.write")));
            prohibido(delete("/v1/api/client-equipments/" + ID + "/photo").with(conRoles("equipment.read")));

            prohibido(patch("/v1/api/client-equipments/" + ID + "/service-area/" + ID)
                    .with(conRoles("equipment.write")));
            prohibido(post("/v1/api/service-areas/" + ID + "/equipments")
                    .with(conRoles("equipment.write"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(unEquipoDeCliente()));
        }

        @Test
        @DisplayName("con equipment.assign se vincula y se traslada, pero no se da de baja")
        void equipmentAssignNoDaDeBaja() throws Exception {
            autorizado(patch("/v1/api/client-equipments/" + ID + "/service-area/" + ID)
                    .with(conRoles("equipment.assign")));
            autorizado(post("/v1/api/service-areas/" + ID + "/equipments")
                    .with(conRoles("equipment.assign"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(unEquipoDeCliente()));

            prohibido(delete("/v1/api/client-equipments/" + ID).with(conRoles("equipment.assign")));
        }
    }

    /**
     * Los perfiles de los grupos del realm, con los roles leídos del archivo que se importa en
     * Keycloak. Si el realm cambia, estas pruebas cambian de significado en el acto, que es
     * exactamente lo que se quiere: obligan a revisar qué acaba de abrirse o cerrarse.
     */
    @Nested
    @DisplayName("los perfiles de los grupos del realm")
    class PerfilesDeLosGrupos {

        @Test
        @DisplayName("un ingeniero lee todo lo que necesita para trabajar")
        void elIngenieroLeeLoQueNecesita() throws Exception {
            autorizado(get("/v1/api/persons").with(comoElGrupo("engineers")));
            autorizado(get("/v1/api/countries").with(comoElGrupo("engineers")));
            autorizado(get("/v1/api/clients").with(comoElGrupo("engineers")));
            autorizado(get("/v1/api/service-areas/" + ID).with(comoElGrupo("engineers")));
            autorizado(get("/v1/api/brands").with(comoElGrupo("engineers")));
        }

        @Test
        @DisplayName("un ingeniero mantiene el parque de equipos: corrige, da de baja, vincula y traslada")
        void elIngenieroMantieneLosEquipos() throws Exception {
            autorizado(delete("/v1/api/brands/" + ID).with(comoElGrupo("engineers")));
            autorizado(delete("/v1/api/client-equipments/" + ID).with(comoElGrupo("engineers")));
            autorizado(patch("/v1/api/client-equipments/" + ID + "/service-area/" + ID)
                    .with(comoElGrupo("engineers")));
        }

        @Test
        @DisplayName("un ingeniero da de alta el equipo de un area de servicio")
        void elIngenieroVinculaEquipos() throws Exception {
            // Vincular un equipo a un area es la unica alta que el ingeniero hace, y es la que da
            // sentido a que lleve equipment.assign. Las demas pruebas del perfil miran DELETE y
            // PATCH; sin esta, el POST del oficio del ingeniero no lo mira nadie.
            autorizado(post("/v1/api/service-areas/" + ID + "/equipments")
                    .with(comoElGrupo("engineers"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(unEquipoDeCliente()));
        }

        @Test
        @DisplayName("un ingeniero asigna equipos pero no nombra supervisores")
        void elIngenieroNoNombraSupervisores() throws Exception {
            // Un ingeniero nombrado o nombrando supervisores decidiria quien aprueba su propio
            // trabajo. Hasta V53 era el mismo cuidado con los encargados y engineer.assign.
            autorizado(patch("/v1/api/client-equipments/" + ID + "/service-area/" + ID)
                    .with(comoElGrupo("engineers")));

            prohibido(delete("/v1/api/clients/" + ID + "/supervisors/" + ID).with(comoElGrupo("engineers")));
        }

        @Test
        @DisplayName("un ingeniero consulta personas y paises pero no los modifica")
        void elIngenieroLeeSinEscribirFueraDeSuOficio() throws Exception {
            // Lleva person.read y location.read porque necesita ver a quien llamar y donde ir, pero
            // ninguna de las dos autoridades de escritura. Dar de baja una ciudad o una persona son
            // las operaciones vecinas de las que si puede hacer, y por eso conviene fijarlas.
            autorizado(get("/v1/api/persons").with(comoElGrupo("engineers")));

            prohibido(delete("/v1/api/persons/" + ID).with(comoElGrupo("engineers")));
            prohibido(delete("/v1/api/cities/" + ID).with(comoElGrupo("engineers")));
            prohibido(delete("/v1/api/countries/" + ID).with(comoElGrupo("engineers")));
        }

        @Test
        @DisplayName("un ingeniero no da de alta clientes, paises ni supervisores")
        void elIngenieroNoDaDeAltaNada() throws Exception {
            prohibido(post("/v1/api/clients")
                    .with(comoElGrupo("engineers"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(unCliente()));
            prohibido(post("/v1/api/countries")
                    .with(comoElGrupo("engineers"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(unPais()));
            prohibido(post("/v1/api/persons/supervisors")
                    .with(comoElGrupo("engineers"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(unSupervisor()));
        }

        @Test
        @DisplayName("un ingeniero tampoco da de baja al cliente ni a su sede")
        void elIngenieroNoDaDeBajaAlCliente() throws Exception {
            prohibido(delete("/v1/api/clients/" + ID).with(comoElGrupo("engineers")));
            prohibido(delete("/v1/api/headquarters/" + ID).with(comoElGrupo("engineers")));
            prohibido(delete("/v1/api/service-areas/" + ID).with(comoElGrupo("engineers")));
        }

        @Test
        @DisplayName("un cliente lee su ficha, sus areas y sus equipos")
        void elClienteLeeLoSuyo() throws Exception {
            autorizado(get("/v1/api/clients").with(comoElGrupo("clients")));
            autorizado(get("/v1/api/service-areas/" + ID).with(comoElGrupo("clients")));
            autorizado(get("/v1/api/client-equipments").with(comoElGrupo("clients")));
        }

        @Test
        @DisplayName("un cliente si retira lo que otra empresa le hizo a su equipo, y nada mas del equipo (V61)")
        void elClienteAnotaElHistorialExterno() throws Exception {
            // El alcance, no la autoridad, lo limita a sus equipos: eso lo prueba la de integracion.
            autorizado(delete("/v1/api/client-equipments/" + ID + "/external-interventions/" + ID)
                    .with(comoElGrupo("clients")));
            prohibido(delete("/v1/api/client-equipments/" + ID + "/photo").with(comoElGrupo("clients")));
        }

        @Test
        @DisplayName("un cliente no escribe nada en ningun modulo")
        void elClienteNoEscribeNada() throws Exception {
            prohibido(delete("/v1/api/clients/" + ID).with(comoElGrupo("clients")));
            prohibido(delete("/v1/api/clients/" + ID + "/emails/" + ID).with(comoElGrupo("clients")));
            prohibido(delete("/v1/api/service-areas/" + ID).with(comoElGrupo("clients")));
            prohibido(delete("/v1/api/brands/" + ID).with(comoElGrupo("clients")));
            prohibido(delete("/v1/api/client-equipments/" + ID).with(comoElGrupo("clients")));
        }

        @Test
        @DisplayName("un cliente no ve personas ni paises, ni se nombra supervisor de otro cliente")
        void elClienteNoVeLoQueNoEsSuyo() throws Exception {
            prohibido(get("/v1/api/persons").with(comoElGrupo("clients")));
            prohibido(get("/v1/api/countries").with(comoElGrupo("clients")));
            prohibido(delete("/v1/api/clients/" + ID + "/supervisors/" + ID).with(comoElGrupo("clients")));
        }

        @Test
        @DisplayName("un supervisor del cliente aprueba sus ordenes pero no las escribe (V54)")
        void elClienteApruebaSinEscribir() throws Exception {
            // Que aprobar tenga autoridad propia es justo esto: work-order.write le dejaria cancelar la
            // orden o cambiar su alcance.
            autorizado(post("/v1/api/work-orders/" + ID + "/approval/mine").with(comoElGrupo("clients")));

            prohibido(delete("/v1/api/work-orders/" + ID).with(comoElGrupo("clients")));
        }

        @Test
        @DisplayName("un supervisor del cliente guarda la firma con que aprueba (V55)")
        void elClienteGuardaSuFirma() throws Exception {
            // Con report.write, como hasta V55, no podia: es la de quien cierra informes.
            autorizado(patch("/v1/api/persons/me/signature")
                    .with(comoElGrupo("clients"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"imagen\":\"data:image/png;base64,iVBORw0KGgo=\"}"));
            prohibido(patch("/v1/api/persons/me/signature")
                    .with(conRoles("report.write"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"imagen\":\"data:image/png;base64,iVBORw0KGgo=\"}"));
        }

        @Test
        @DisplayName("un ingeniero registra la aprobacion en sitio")
        void elIngenieroRegistraLaAprobacion() throws Exception {
            autorizado(post("/v1/api/work-orders/" + ID + "/approval")
                    .with(comoElGrupo("engineers"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"idSupervisor\":\"" + ID + "\",\"imagen\":\"data:image/png;base64,iVBORw0KGgo=\"}"));
        }

        @Test
        @DisplayName("un cliente ve sus equipos pero no vincula ninguno a un area")
        void elClienteNoVinculaEquipos() throws Exception {
            // Lleva equipment.read y service-area.read, que son las dos autoridades que intervienen
            // en la ruta de vincular. Tenerlas ambas y aun asi no poder vincular es lo que demuestra
            // que la operacion pide equipment.assign y no se contenta con leer los dos extremos.
            prohibido(post("/v1/api/service-areas/" + ID + "/equipments")
                    .with(comoElGrupo("clients"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(unEquipoDeCliente()));
        }

        @Test
        @DisplayName("un administrador del realm escribe en todos los modulos")
        void elAdministradorEscribeEnTodo() throws Exception {
            // Los otros dos grupos se comprueban con los roles del realm; este se comprobaba solo
            // con admin.full a secas. Pero el realm no le da admin.full a solas: le da los dieciocho
            // roles a la vez. Si la expansion se estorbara con los roles ya presentes, o si el realm
            // dejara de incluir admin.full en el grupo, solo lo veria una prueba que use el grupo.
            autorizado(delete("/v1/api/persons/" + ID).with(comoElGrupo("admins")));
            autorizado(delete("/v1/api/countries/" + ID).with(comoElGrupo("admins")));
            autorizado(delete("/v1/api/clients/" + ID).with(comoElGrupo("admins")));
            autorizado(delete("/v1/api/service-areas/" + ID).with(comoElGrupo("admins")));
            autorizado(delete("/v1/api/clients/" + ID + "/supervisors/" + ID).with(comoElGrupo("admins")));
            autorizado(delete("/v1/api/client-equipments/" + ID).with(comoElGrupo("admins")));
            autorizado(patch("/v1/api/client-equipments/" + ID + "/service-area/" + ID)
                    .with(comoElGrupo("admins")));
        }
    }

    /**
     * Escoger qué contactos de un cliente salen en sus documentos (V76): solo {@code client.write}, es decir los
     * administradores. Un ingeniero ve la hoja de vida y no lo cambia (R13).
     */
    @Nested
    @DisplayName("escoger los contactos de los documentos")
    class ContactosEnDocumentos {

        private MockHttpServletRequestBuilder escoger() {
            return patch("/v1/api/clients/" + ID + "/document-contacts")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"idsTelefonos\": [], \"idsCorreos\": []}");
        }

        @Test
        @DisplayName("client.write escoge")
        void clientWriteEscoge() throws Exception {
            autorizado(escoger().with(conRoles("client.write")));
            autorizado(escoger().with(comoElGrupo("admins")));
        }

        @Test
        @DisplayName("ni client.read, ni un ingeniero, ni la cuenta de un cliente escogen")
        void losDemasNo() throws Exception {
            prohibido(escoger().with(conRoles("client.read")));
            prohibido(escoger().with(comoElGrupo("engineers")));
            prohibido(escoger().with(comoElGrupo("clients")));
        }
    }

    /**
     * Pasar equipos a otra área por lote (2026-12-18, R24): {@code equipment.assign}, la misma del traslado de
     * uno. La tienen los administradores y los ingenieros. Lleva cuerpo válido para que el 403 sea de la
     * autoridad y no un 400 de la validación.
     */
    @Nested
    @DisplayName("pasar equipos a otra area por lote")
    class TrasladoPorLote {

        private MockHttpServletRequestBuilder pasar() {
            return patch("/v1/api/client-equipments/service-area/" + ID)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"idsEquipos\": [\"" + ID + "\"]}");
        }

        @Test
        @DisplayName("equipment.assign, un administrador y un ingeniero pasan equipos")
        void conEquipmentAssign() throws Exception {
            autorizado(pasar().with(conRoles("equipment.assign")));
            autorizado(pasar().with(comoElGrupo("admins")));
            autorizado(pasar().with(comoElGrupo("engineers")));
        }

        @Test
        @DisplayName("ni equipment.write, ni equipment.read, ni la cuenta de un cliente pasan equipos")
        void losDemasNo() throws Exception {
            prohibido(pasar().with(conRoles("equipment.write")));
            prohibido(pasar().with(conRoles("equipment.read")));
            prohibido(pasar().with(conRoles("service-area.write")));
            prohibido(pasar().with(comoElGrupo("clients")));
        }
    }

    private static String unCliente() {
        return """
               {"documento":"900123456","tipoIdentificacion":"NIT_JURIDICO","razonSocial":"Hospital Central"}
               """;
    }

    private static String unPais() {
        return """
               {"codigoIso":"COL","nombre":"Colombia"}
               """;
    }

    private static String unSupervisor() {
        return """
               {"cedula":"1234567890","primerNombre":"Ada","primerApellido":"Lovelace",
                "nombreUsuario":"ada",
                "emailPersonList":[{"correoPersona":"ada@hospital.com"}]}
               """;
    }

    private static String unEquipoDeCliente() {
        return """
               {"serie":"SN-0001","idModelo":"%s"}
               """.formatted(ID);
    }

    /**
     * El certificado en PDF de un patrón (V77): subir, leer y confirmar es solo de los administradores, con
     * {@code equipment-certificate.write}. {@code equipment.write} no basta, porque la tienen los ingenieros: cada
     * lectura cuesta y lo confirmado cambia la incertidumbre con la que se calibra. Saber si el servidor lee es de
     * cualquiera que vea el catálogo.
     */
    @Nested
    @DisplayName("el certificado en PDF de un equipo patron")
    class CertificadoDelPatron {

        private static final String RAIZ = "/v1/api/reference-standards";
        private static final String CONFIRMAR = "{\"idLectura\": \"" + ID + "\", \"certificado\": \"C-1\","
                + " \"vencimientoCertificado\": \"2027-01-31\", \"incertidumbres\": [], \"serieConfirmada\": false}";

        private List<RequestBuilder> escrituras(RequestPostProcessor quien) {
            return List.of(
                    multipart(RAIZ + "/" + ID + "/certificate-readings")
                            .file(new org.springframework.mock.web.MockMultipartFile("archivo", "c.pdf",
                                    "application/pdf", "%PDF-1.7".getBytes()))
                            .param("leer", "false").with(quien),
                    post(RAIZ + "/" + ID + "/certificates").with(quien).contentType(MediaType.APPLICATION_JSON)
                            .content(CONFIRMAR));
        }

        @Test
        @DisplayName("el grupo de administradores sube y confirma")
        void administradores() throws Exception {
            for (RequestBuilder peticion : escrituras(comoElGrupo("admins"))) {
                autorizado(peticion);
            }
        }

        @Test
        @DisplayName("admin.full solo, por la expansion, sube y confirma")
        void porLaExpansion() throws Exception {
            for (RequestBuilder peticion : escrituras(conRoles("admin.full"))) {
                autorizado(peticion);
            }
        }

        @ParameterizedTest(name = "{0} no sube ni confirma")
        @ValueSource(strings = {"engineers", "clients"})
        @DisplayName("ni ingenieros ni clientes suben ni confirman")
        void niIngenierosNiClientes(String grupo) throws Exception {
            for (RequestBuilder peticion : escrituras(comoElGrupo(grupo))) {
                prohibido(peticion);
            }
        }

        @Test
        @DisplayName("equipment.write no basta para subir ni para confirmar")
        void escribirEquiposNoBasta() throws Exception {
            for (RequestBuilder peticion : escrituras(conRoles("equipment.write", "equipment.read"))) {
                prohibido(peticion);
            }
        }

        @ParameterizedTest(name = "{0} ve el PDF")
        @ValueSource(strings = {"admins", "engineers"})
        @DisplayName("administradores e ingenieros ven el PDF del certificado")
        void verElPdf(String grupo) throws Exception {
            autorizado(get(RAIZ + "/" + ID + "/certificates/" + "a".repeat(64)).with(comoElGrupo(grupo)));
        }

        @Test
        @DisplayName("la cuenta de un cliente no ve el PDF del certificado, aunque lea el catalogo (R11)")
        void elClienteNoVeElPdf() throws Exception {
            prohibido(get(RAIZ + "/" + ID + "/certificates/" + "a".repeat(64)).with(comoElGrupo("clients")));
            prohibido(get(RAIZ + "/" + ID + "/certificates/" + "a".repeat(64)).with(conRoles("equipment.read")));
        }

        @ParameterizedTest(name = "{0} sabe si el servidor lee")
        @ValueSource(strings = {"admins", "engineers", "clients"})
        @DisplayName("saber si el servidor lee es de quien ve el catalogo")
        void disponibilidad(String grupo) throws Exception {
            autorizado(get(RAIZ + "/certificate-reading").with(comoElGrupo(grupo)));
            prohibido(get(RAIZ + "/certificate-reading").with(conRoles("client.read")));
        }
    }
}

package com.malphasos.malphasos.bootstrap.config.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Cada rol en los cuatro puntos de entrada del certificado de un patrón (QA, V77), de extremo a extremo: con la
 * seguridad encendida, los roles que el realm da a cada grupo y los servicios y la base de verdad, no un doble. Quien
 * sube y confirma queda anotado si tiene ficha; el SuperUsuario, que no la tiene, queda nulo. Datos inventados; borra
 * lo que inserta.
 */
@SpringBootTest(properties = {"app.security.enabled=true", "app.security.client-id=malphasos-api"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StandardCertificateRolesIntegrationTest {

    private static final String RUTA = "/v1/api/reference-standards";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private JwtDecoder jwtDecoder;

    private UUID patron;
    private final List<String> huellas = new ArrayList<>();
    private final List<UUID> personas = new ArrayList<>();

    /** El token es «sub~rol~rol»: el doble del decodificador lo convierte en un JWT con ese sujeto y esos roles. */
    @BeforeEach
    void preparar() throws Exception {
        when(jwtDecoder.decode(anyString())).thenAnswer(invocacion -> {
            String[] partes = invocacion.getArgument(0, String.class).split("~");
            List<String> roles = Arrays.asList(partes).subList(1, partes.length);
            Instant ahora = Instant.now();
            return Jwt.withTokenValue(String.join("~", partes)).header("alg", "none").subject(partes[0])
                    .claim("resource_access", Map.of(RealmFixture.CLIENT_API, Map.of("roles", roles)))
                    .issuedAt(ahora).expiresAt(ahora.plusSeconds(300)).build();
        });

        String creado = mockMvc.perform(post(RUTA).with(superUsuario()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "Patrón de ejemplo roles", "serie": "ROL-%d", "certificado": "CAL-1",
                                 "vencimientoCertificado": "2027-03-31"}
                                """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        patron = UUID.fromString(JsonPath.read(creado, "$.id"));
    }

    @AfterEach
    void borrar() {
        jdbc.update("DELETE FROM lectura_certificado WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM certificado_anterior_patron WHERE k_id_equipo_patron = ?", patron);
        jdbc.update("DELETE FROM equipo_patron WHERE k_id_equipo_patron = ?", patron);
        for (String huella : huellas) {
            jdbc.update("DELETE FROM archivo_certificado WHERE k_huella = ?", huella);
        }
        for (UUID persona : personas) {
            jdbc.update("DELETE FROM persona WHERE k_identificador = ?", persona);
        }
    }

    private static RequestPostProcessor como(UUID sub, Set<String> roles) {
        return peticion -> {
            peticion.addHeader("Authorization", "Bearer " + sub + "~" + String.join("~", roles));
            return peticion;
        };
    }

    private static RequestPostProcessor superUsuario() {
        return como(UUID.randomUUID(), Set.of(ApiAuthority.SUPER_ADMIN_FULL));
    }

    private static RequestPostProcessor grupo(String grupo) {
        return como(UUID.randomUUID(), RealmFixture.rolesDelGrupo(grupo));
    }

    private UUID unaFicha() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO persona (k_identificador, k_cedula, n_primer_nombre, n_primer_apellido, t_tipo_persona)
                VALUES (?, ?, 'Ana', 'Ejemplo', 'ADMIN')
                """, id, String.valueOf(System.nanoTime()).substring(4));
        personas.add(id);
        return id;
    }

    private AbstractMockHttpServletRequestBuilder<?> subir(byte[] pdf) {
        huellas.add(CertificateFile.huellaDe(pdf));
        return multipart(RUTA + "/" + patron + "/certificate-readings")
                .file(new MockMultipartFile("archivo", "certificado-roles.pdf", "application/pdf", pdf))
                .param("leer", "false");
    }

    private AbstractMockHttpServletRequestBuilder<?> confirmar(String idLectura) {
        return post(RUTA + "/" + patron + "/certificates").contentType(MediaType.APPLICATION_JSON).content("""
                {"idLectura": "%s", "certificado": "CAL-2", "empresaCalibradora": null, "fechaCalibracion": null,
                 "vencimientoCertificado": "2028-01-31", "rango": null, "resolucion": null, "incertidumbres": [],
                 "serieConfirmada": false}
                """.formatted(idLectura));
    }

    private AbstractMockHttpServletRequestBuilder<?> pdf(String huella) {
        return get(RUTA + "/" + patron + "/certificates/" + huella);
    }

    private String subirComoSuper(byte[] pdf) throws Exception {
        return JsonPath.read(mockMvc.perform(subir(pdf).with(superUsuario())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    @Test
    @DisplayName("el SuperUsuario sin ficha sube, confirma y ve el PDF, y queda anotado como nadie")
    void superUsuarioSinFicha() throws Exception {
        byte[] documento = PdfDePrueba.conPaginas(1, "roles-super");
        String huella = CertificateFile.huellaDe(documento);

        mockMvc.perform(get(RUTA + "/certificate-reading").with(superUsuario())).andExpect(status().isOk());
        String lectura = subirComoSuper(documento);
        mockMvc.perform(confirmar(lectura).with(superUsuario()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificadoPdf.huella").value(huella))
                .andExpect(jsonPath("$.certificadoPdf.subidoPor").isEmpty());
        mockMvc.perform(pdf(huella).with(superUsuario())).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT k_id_operador FROM archivo_certificado WHERE k_huella = ?",
                UUID.class, huella)).isNull();
        assertThat(jdbc.queryForList("SELECT k_id_operador, k_id_operador_confirmo FROM lectura_certificado"
                + " WHERE k_id_lectura = ?::uuid", lectura).getFirst().values()).containsOnlyNulls();
    }

    @Test
    @DisplayName("un administrador con ficha sube y confirma, y queda anotado quién lo hizo")
    void administradorConFicha() throws Exception {
        UUID ana = unaFicha();
        RequestPostProcessor admin = como(ana, RealmFixture.rolesDelGrupo("admins"));
        byte[] documento = PdfDePrueba.conPaginas(1, "roles-admin");
        String huella = CertificateFile.huellaDe(documento);

        String lectura = JsonPath.read(mockMvc.perform(subir(documento).with(admin)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        mockMvc.perform(confirmar(lectura).with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificadoPdf.subidoPor").value(org.hamcrest.Matchers.containsString("Ana")));
        mockMvc.perform(pdf(huella).with(admin)).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT k_id_operador FROM archivo_certificado WHERE k_huella = ?",
                UUID.class, huella)).isEqualTo(ana);
        assertThat(jdbc.queryForObject("SELECT k_id_operador_confirmo FROM lectura_certificado"
                + " WHERE k_id_lectura = ?::uuid", UUID.class, lectura)).isEqualTo(ana);
    }

    @Test
    @DisplayName("un ingeniero sabe si el servidor lee y ve el PDF, pero no sube ni confirma (403)")
    void ingeniero() throws Exception {
        byte[] documento = PdfDePrueba.conPaginas(1, "roles-ingeniero");
        String lectura = subirComoSuper(documento);

        mockMvc.perform(get(RUTA + "/certificate-reading").with(grupo("engineers"))).andExpect(status().isOk());
        mockMvc.perform(pdf(CertificateFile.huellaDe(documento)).with(grupo("engineers")))
                .andExpect(status().isOk());
        mockMvc.perform(subir(PdfDePrueba.conPaginas(1, "roles-ingeniero-2")).with(grupo("engineers")))
                .andExpect(status().isForbidden());
        mockMvc.perform(confirmar(lectura).with(grupo("engineers"))).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT n_estado FROM lectura_certificado WHERE k_id_lectura = ?::uuid",
                String.class, lectura)).isEqualTo("SUBIDA");
    }

    @Test
    @DisplayName("un cliente lee el catálogo y sabe si el servidor lee, pero con una huella que conoce no ve el PDF")
    void cliente() throws Exception {
        byte[] documento = PdfDePrueba.conPaginas(1, "roles-cliente");
        String huella = CertificateFile.huellaDe(documento);
        mockMvc.perform(confirmar(subirComoSuper(documento)).with(superUsuario())).andExpect(status().isOk());

        mockMvc.perform(get(RUTA + "/certificate-reading").with(grupo("clients"))).andExpect(status().isOk());
        mockMvc.perform(get(RUTA).with(grupo("clients"))).andExpect(status().isOk());
        mockMvc.perform(get(RUTA + "/" + patron).with(grupo("clients"))).andExpect(status().isOk());
        mockMvc.perform(pdf(huella).with(grupo("clients"))).andExpect(status().isForbidden());
        mockMvc.perform(subir(PdfDePrueba.conPaginas(1, "roles-cliente-2")).with(grupo("clients")))
                .andExpect(status().isForbidden());
        mockMvc.perform(confirmar(UUID.randomUUID().toString()).with(grupo("clients")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("sin token, los cuatro responden 401")
    void sinToken() throws Exception {
        mockMvc.perform(get(RUTA + "/certificate-reading")).andExpect(status().isUnauthorized());
        mockMvc.perform(subir(PdfDePrueba.conPaginas(1, "roles-anonimo"))).andExpect(status().isUnauthorized());
        mockMvc.perform(confirmar(UUID.randomUUID().toString())).andExpect(status().isUnauthorized());
        mockMvc.perform(pdf("a".repeat(64))).andExpect(status().isUnauthorized());
    }
}

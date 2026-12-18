package com.malphasos.malphasos.client.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.client.application.ports.output.ClientPersistencePort;
import com.malphasos.malphasos.client.domain.client.Client;
import com.malphasos.malphasos.client.domain.client.IdentificationType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Escoger los contactos de los documentos de un cliente (V76) de punta a punta, contra la base real (QA,
 * 2026-12-18, pedido por la revisión de seguridad): un identificador de otro cliente que sí existe no se distingue de
 * uno inventado, y no toca las marcas de ninguno de los dos. Borra lo que inserta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ClientDocumentContactsIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ClientPersistencePort clientes;
    @Autowired private JdbcTemplate jdbcTemplate;

    private final List<UUID> creados = new ArrayList<>();

    @AfterEach
    void borrar() {
        for (UUID id : creados) {
            jdbcTemplate.update("DELETE FROM telefono_cliente WHERE k_id_cliente = ?", id);
            jdbcTemplate.update("DELETE FROM correo_cliente WHERE k_id_cliente = ?", id);
            jdbcTemplate.update("DELETE FROM cliente WHERE k_id_cliente = ?", id);
        }
    }

    private static String unico() {
        return String.format("%010d", Math.floorMod(System.nanoTime(), 10_000_000_000L));
    }

    private Client unCliente(String... telefonos) {
        Client cliente = Client.create(unico(), IdentificationType.NIT_JURIDICO, "Hospital QA " + unico(), null,
                "Q" + String.format("%05d", Math.floorMod(System.nanoTime(), 100_000L)));
        for (String telefono : telefonos) {
            cliente.addPhone(telefono);
        }
        cliente.addEmail("contacto" + unico() + "@ejemplo.test");
        Client guardado = clientes.save(cliente);
        creados.add(guardado.getId());

        return guardado;
    }

    /** Las marcas de los teléfonos y correos de un cliente, por identificador. */
    private Map<String, Object> marcas(UUID cliente) {
        return Map.of(
                "telefonos", jdbcTemplate.queryForList(
                        "SELECT k_id_telefono_cliente, b_en_documentos FROM telefono_cliente WHERE k_id_cliente = ?"
                                + " ORDER BY i_orden", cliente),
                "correos", jdbcTemplate.queryForList(
                        "SELECT k_id_correo_cliente, b_en_documentos FROM correo_cliente WHERE k_id_cliente = ?"
                                + " ORDER BY i_orden", cliente));
    }

    private String escogerTelefono(UUID cliente, UUID telefono) throws Exception {
        String cuerpo = "{\"idsTelefonos\":[\"" + telefono + "\"],\"idsCorreos\":[]}";

        return mockMvc.perform(patch("/v1/api/clients/{id}/document-contacts", cliente)
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpo)
                        .with(jwt().authorities(new SimpleGrantedAuthority("client.write"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_CLIENT_005"))
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("el telefono de otro cliente responde 400 ERR_CLIENT_005 como uno inventado, y no cambia ninguna marca")
    void telefonoDeOtroCliente() throws Exception {
        Client a = unCliente("6011111111", "6012222222");
        Client b = unCliente("6019999999");
        // B ya tiene escogido su telefono: no debe perder la marca, y A no debe ganar la suya.
        b.chooseDocumentContacts(List.of(b.getTelefonos().getFirst().getId()), List.of());
        clientes.save(b);
        Map<String, Object> antesA = marcas(a.getId());
        Map<String, Object> antesB = marcas(b.getId());
        UUID ajeno = b.getTelefonos().getFirst().getId();
        UUID inventado = UUID.randomUUID();

        String conAjeno = escogerTelefono(a.getId(), ajeno);
        String conInventado = escogerTelefono(a.getId(), inventado);

        List<String> detalleAjeno = JsonPath.read(conAjeno, "$.details");
        List<String> detalleInventado = JsonPath.read(conInventado, "$.details");
        assertThat(detalleAjeno).singleElement().asString().contains(ajeno.toString());
        // El mismo texto salvo el identificador que se mando: no cuenta que el ajeno existe en otro cliente.
        assertThat(detalleAjeno.getFirst().replace(ajeno.toString(), "<id>"))
                .isEqualTo(detalleInventado.getFirst().replace(inventado.toString(), "<id>"));
        assertThat((String) JsonPath.read(conAjeno, "$.message"))
                .isEqualTo(JsonPath.read(conInventado, "$.message"));
        assertThat(marcas(a.getId())).isEqualTo(antesA);
        assertThat(marcas(b.getId())).isEqualTo(antesB);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT b_en_documentos FROM telefono_cliente WHERE k_id_telefono_cliente = ?",
                        Boolean.class, ajeno))
                .isTrue();
    }
}

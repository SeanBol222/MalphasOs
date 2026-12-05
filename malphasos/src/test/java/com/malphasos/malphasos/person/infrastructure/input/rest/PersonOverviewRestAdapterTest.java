package com.malphasos.malphasos.person.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.person.application.model.overview.PersonOverview;
import com.malphasos.malphasos.person.application.model.overview.PersonOverviewQuery;
import com.malphasos.malphasos.person.application.model.overview.SupervisedClient;
import com.malphasos.malphasos.person.application.ports.input.PersonOverviewServicePort;
import com.malphasos.malphasos.person.domain.person.PersonType;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Contrato HTTP del listado de personas (2026-12-04). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PersonOverviewRestAdapterTest {

    private static final String RUTA = "/v1/api/persons/overview";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private PersonOverviewServicePort personOverviewServicePort;

    private static final PersonOverview VACIO = new PersonOverview(List.of(), 0, 0, 15, Map.of());

    private PersonOverviewQuery consultaPedida() {
        ArgumentCaptor<PersonOverviewQuery> consulta = ArgumentCaptor.forClass(PersonOverviewQuery.class);
        verify(personOverviewServicePort).list(consulta.capture());
        return consulta.getValue();
    }

    @Test
    @DisplayName("responde la pagina con cada persona, su correo y sus clientes, y los conteos por tipo")
    void unaPagina() throws Exception {
        UUID id = UUID.randomUUID();
        UUID cliente = UUID.randomUUID();
        when(personOverviewServicePort.list(any())).thenReturn(new PersonOverview(
                List.of(new PersonOverview.Row(id, "1012345678", "Ana", null, "Ruiz", "Gómez",
                        PersonType.SUPERVISOR, true, "ana@hospital.co",
                        List.of(new SupervisedClient(cliente, "Hospital Central", "Jefe de biomédica")))),
                143, 0, 15, Map.of(PersonType.ENGINEER, 14L, PersonType.SUPERVISOR, 143L)));

        mockMvc.perform(get(RUTA).with(jwt().authorities(new SimpleGrantedAuthority("person.read"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filas[0].identificador").value(id.toString()))
                .andExpect(jsonPath("$.filas[0].segundoApellido").value("Gómez"))
                .andExpect(jsonPath("$.filas[0].tipoPersona").value("SUPERVISOR"))
                .andExpect(jsonPath("$.filas[0].correo").value("ana@hospital.co"))
                .andExpect(jsonPath("$.filas[0].clientes[0].idCliente").value(cliente.toString()))
                .andExpect(jsonPath("$.filas[0].clientes[0].cargo").value("Jefe de biomédica"))
                .andExpect(jsonPath("$.total").value(143))
                .andExpect(jsonPath("$.porTipo.ENGINEER").value(14))
                .andExpect(jsonPath("$.porTipo.ADMIN").value(0));
    }

    @Test
    @DisplayName("la busqueda, los tipos y la pagina llegan a la consulta; el tamano por defecto es 15")
    void parametros() throws Exception {
        when(personOverviewServicePort.list(any())).thenReturn(VACIO);

        mockMvc.perform(get(RUTA).param("q", " ana ").param("tipo", "ADMIN", "SUPER_ADMIN").param("pagina", "2")
                        .with(jwt().authorities(new SimpleGrantedAuthority("person.read"))))
                .andExpect(status().isOk());

        assertThat(consultaPedida()).isEqualTo(new PersonOverviewQuery(
                "ana", Set.of(PersonType.ADMIN, PersonType.SUPER_ADMIN), false, 2, 15));
    }

    @Test
    @DisplayName("sin client.read no se dicen los clientes de cada persona; con ella, si")
    void losClientesSoloConSuAutoridad() throws Exception {
        when(personOverviewServicePort.list(any())).thenReturn(VACIO);

        mockMvc.perform(get(RUTA).with(jwt().authorities(new SimpleGrantedAuthority("person.read"))))
                .andExpect(status().isOk());
        assertThat(consultaPedida().conClientes()).isFalse();

        clearInvocations(personOverviewServicePort);
        mockMvc.perform(get(RUTA).with(jwt().authorities(
                        new SimpleGrantedAuthority("person.read"), new SimpleGrantedAuthority("client.read"))))
                .andExpect(status().isOk());
        assertThat(consultaPedida().conClientes()).isTrue();
    }

    @Test
    @DisplayName("el listado aparece en el grupo de OpenAPI del modulo")
    void documentado() throws Exception {
        String docs = mockMvc.perform(get("/v3/api-docs/person"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(docs).contains(RUTA);
    }
}

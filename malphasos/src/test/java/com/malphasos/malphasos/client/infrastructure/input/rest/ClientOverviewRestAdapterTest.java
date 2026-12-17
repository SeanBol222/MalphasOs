package com.malphasos.malphasos.client.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.client.application.model.ClientOverview;
import com.malphasos.malphasos.client.application.model.ClientOverviewQuery;
import com.malphasos.malphasos.client.application.model.ClientSituation;
import com.malphasos.malphasos.client.application.ports.input.ClientOverviewServicePort;
import com.malphasos.malphasos.client.domain.client.IdentificationType;
import com.malphasos.malphasos.client.infrastructure.input.security.ReadScopeResolver;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import java.time.LocalDateTime;
import java.util.List;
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

/** Contrato HTTP del listado de clientes (2026-12-04). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ClientOverviewRestAdapterTest {

    private static final String RUTA = "/v1/api/clients/overview";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private ClientOverviewServicePort clientOverviewServicePort;
    @MockitoBean private ReadScopeResolver readScopeResolver;

    private ClientOverviewQuery consultaPedida() {
        ArgumentCaptor<ClientOverviewQuery> consulta = ArgumentCaptor.forClass(ClientOverviewQuery.class);
        verify(clientOverviewServicePort).list(consulta.capture(), any());
        return consulta.getValue();
    }

    @Test
    @DisplayName("responde la pagina con cada cliente ya contado y los totales del encabezado")
    void unaPagina() throws Exception {
        UUID id = UUID.randomUUID();
        when(clientOverviewServicePort.list(any(), any())).thenReturn(new ClientOverview(
                List.of(new ClientOverview.Row(id, "HCPN", "Hospital Central", "830067597-4",
                        IdentificationType.NIT_JURIDICO, true, List.of("Bogotá", "Chía"), 2, 46L, 3L,
                        LocalDateTime.of(2024, 12, 16, 12, 0))),
                108, 0, 15, new ClientOverview.Totals(108, 184, 3006L),
                new ClientOverview.Situations(108, 14, 22, 5)));

        mockMvc.perform(get(RUTA).with(jwt().authorities(
                        new SimpleGrantedAuthority("client.read"), new SimpleGrantedAuthority("equipment.read"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filas[0].id").value(id.toString()))
                .andExpect(jsonPath("$.filas[0].tipoIdentificacion").value("NIT_JURIDICO"))
                .andExpect(jsonPath("$.filas[0].ciudades[1]").value("Chía"))
                .andExpect(jsonPath("$.filas[0].sedes").value(2))
                .andExpect(jsonPath("$.filas[0].equipos").value(46))
                .andExpect(jsonPath("$.filas[0].fueraDeServicio").value(3))
                .andExpect(jsonPath("$.situaciones.fueraDeServicio").value(14))
                .andExpect(jsonPath("$.situaciones.sinServicioUnAnio").value(22))
                .andExpect(jsonPath("$.situaciones.sinEquipos").value(5))
                .andExpect(jsonPath("$.filas[0].ultimoServicio").value("2024-12-16T12:00:00"))
                .andExpect(jsonPath("$.total").value(108))
                .andExpect(jsonPath("$.totales.sedes").value(184))
                .andExpect(jsonPath("$.totales.equipos").value(3006));
    }

    @Test
    @DisplayName("la busqueda, los retirados y la pagina llegan a la consulta; el tamano por defecto es 15")
    void parametros() throws Exception {
        when(clientOverviewServicePort.list(any(), any())).thenReturn(
                ClientOverview.empty(new ClientOverviewQuery(null, false, false, 0, 15)));

        mockMvc.perform(get(RUTA).param("q", " policia ").param("retirados", "true").param("pagina", "2")
                        .with(jwt().authorities(new SimpleGrantedAuthority("client.read"))))
                .andExpect(status().isOk());

        assertThat(consultaPedida()).isEqualTo(new ClientOverviewQuery("policia", true, false, 2, 15));
    }

    @Test
    @DisplayName("ciudad, supervisor y situacion llegan a la consulta (2026-12-06)")
    void filtros() throws Exception {
        when(clientOverviewServicePort.list(any(), any())).thenReturn(
                ClientOverview.empty(new ClientOverviewQuery(null, false, true, 0, 15)));
        UUID ciudad = UUID.randomUUID();
        UUID supervisor = UUID.randomUUID();

        mockMvc.perform(get(RUTA).param("idCiudad", ciudad.toString()).param("idSupervisor", supervisor.toString())
                        .param("situacion", "SIN_SERVICIO_UN_ANIO")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("client.read"), new SimpleGrantedAuthority("equipment.read"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.situaciones.todos").value(0));

        assertThat(consultaPedida()).isEqualTo(new ClientOverviewQuery(null, false, true, ciudad, supervisor,
                ClientSituation.SIN_SERVICIO_UN_ANIO, 0, 15));
    }

    @Test
    @DisplayName("sin equipment.read no se cuentan los equipos; con ella, si")
    void losEquiposSoloConSuAutoridad() throws Exception {
        when(clientOverviewServicePort.list(any(), any())).thenReturn(
                ClientOverview.empty(new ClientOverviewQuery(null, false, false, 0, 15)));

        mockMvc.perform(get(RUTA).with(jwt().authorities(new SimpleGrantedAuthority("client.read"))))
                .andExpect(status().isOk());
        assertThat(consultaPedida().conEquipos()).isFalse();

        org.mockito.Mockito.clearInvocations(clientOverviewServicePort);
        mockMvc.perform(get(RUTA).with(jwt().authorities(
                        new SimpleGrantedAuthority("client.read"), new SimpleGrantedAuthority("equipment.read"))))
                .andExpect(status().isOk());
        assertThat(consultaPedida().conEquipos()).isTrue();
    }

    @Test
    @DisplayName("la consulta va al servicio con el alcance de quien pregunta: una cuenta de cliente solo ve los suyos")
    void conElAlcanceDeQuienPregunta() throws Exception {
        ReadScope alcance = ReadScope.ofClients(Set.of(UUID.randomUUID()));
        when(readScopeResolver.scopeFor(any())).thenReturn(alcance);
        when(clientOverviewServicePort.list(any(), any())).thenReturn(new ClientOverview(List.of(), 0, 0, 15,
                new ClientOverview.Totals(0, 0, null), null));

        mockMvc.perform(get(RUTA).with(jwt().authorities(new SimpleGrantedAuthority("client.read"))))
                .andExpect(status().isOk());

        verify(clientOverviewServicePort).list(any(), org.mockito.ArgumentMatchers.eq(alcance));
    }

    @Test
    @DisplayName("el listado aparece en el grupo de OpenAPI del modulo")
    void documentado() throws Exception {
        String docs = mockMvc.perform(get("/v3/api-docs/client"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(docs).contains(RUTA);
    }
}

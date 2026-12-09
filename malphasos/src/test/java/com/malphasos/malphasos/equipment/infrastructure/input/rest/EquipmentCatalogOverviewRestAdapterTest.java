package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogCounts;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverviewQuery;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentCatalogOverviewServicePort;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import java.util.List;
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

/** Contrato HTTP del listado de tipos y de los conteos del catálogo (2026-12-04). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EquipmentCatalogOverviewRestAdapterTest {

    private static final String RUTA = "/v1/api/equipment-types/overview";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private EquipmentCatalogOverviewServicePort servicio;

    private static final EquipmentTypeOverview VACIO = new EquipmentTypeOverview(List.of(), 0, 0, 15);

    private EquipmentTypeOverviewQuery consultaPedida() {
        ArgumentCaptor<EquipmentTypeOverviewQuery> consulta = ArgumentCaptor.forClass(EquipmentTypeOverviewQuery.class);
        verify(servicio).listTypes(consulta.capture());
        return consulta.getValue();
    }

    @Test
    @DisplayName("responde la pagina con cada tipo entero y lo contado de el")
    void unaPagina() throws Exception {
        UUID id = UUID.randomUUID();
        EquipmentType tipo = EquipmentType.rehydrate(id, "Termohigrómetro", "Mide", "Cuidar", "Digital",
                "Uso", "Limpieza", List.of(), true);
        when(servicio.listTypes(any())).thenReturn(new EquipmentTypeOverview(
                List.of(new EquipmentTypeOverview.Row(tipo, 12, 7, "Inspección visual")), 247, 0, 15));

        mockMvc.perform(get(RUTA).with(jwt().authorities(new SimpleGrantedAuthority("equipment.read"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filas[0].tipo.id").value(id.toString()))
                .andExpect(jsonPath("$.filas[0].tipo.tecnologiaPredominante").value("Digital"))
                .andExpect(jsonPath("$.filas[0].modelos").value(12))
                .andExpect(jsonPath("$.filas[0].pasos").value(7))
                .andExpect(jsonPath("$.filas[0].primerPaso").value("Inspección visual"))
                .andExpect(jsonPath("$.total").value(247));
    }

    @Test
    @DisplayName("la busqueda, el sentido y la pagina llegan a la consulta; por defecto de la A a la Z y de 15")
    void parametros() throws Exception {
        when(servicio.listTypes(any())).thenReturn(VACIO);

        mockMvc.perform(get(RUTA).param("q", " temperatura ").param("orden", "desc").param("pagina", "2")
                        .with(jwt().authorities(new SimpleGrantedAuthority("equipment.read"))))
                .andExpect(status().isOk());
        assertThat(consultaPedida()).isEqualTo(new EquipmentTypeOverviewQuery("temperatura", true, 2, 15));

        org.mockito.Mockito.clearInvocations(servicio);
        mockMvc.perform(get(RUTA).with(jwt().authorities(new SimpleGrantedAuthority("equipment.read"))))
                .andExpect(status().isOk());
        assertThat(consultaPedida()).isEqualTo(new EquipmentTypeOverviewQuery(null, false, 0, 15));
    }

    @Test
    @DisplayName("los equipos del catalogo, con sus nombres; la busqueda, el sentido y la pagina llegan a la consulta")
    void equipos() throws Exception {
        UUID id = UUID.randomUUID();
        UUID tipo = UUID.randomUUID();
        when(servicio.listEquipments(any())).thenReturn(new CatalogEquipmentOverview(
                List.of(new CatalogEquipmentOverview.Row(id, tipo, "Tensiómetro", UUID.randomUUID(), "Welch Allyn",
                        true)),
                880, 2, 15));

        mockMvc.perform(get("/v1/api/equipments/overview").param("q", " welch ").param("orden", "desc")
                        .param("pagina", "2")
                        .with(jwt().authorities(new SimpleGrantedAuthority("equipment.read"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filas[0].id").value(id.toString()))
                .andExpect(jsonPath("$.filas[0].idTipoEquipo").value(tipo.toString()))
                .andExpect(jsonPath("$.filas[0].tipo").value("Tensiómetro"))
                .andExpect(jsonPath("$.filas[0].marca").value("Welch Allyn"))
                .andExpect(jsonPath("$.filas[0].estadoActivo").value(true))
                .andExpect(jsonPath("$.total").value(880));

        ArgumentCaptor<CatalogEquipmentOverviewQuery> consulta =
                ArgumentCaptor.forClass(CatalogEquipmentOverviewQuery.class);
        verify(servicio).listEquipments(consulta.capture());
        assertThat(consulta.getValue()).isEqualTo(new CatalogEquipmentOverviewQuery("welch", true, 2, 15));
    }

    @Test
    @DisplayName("los modelos del catalogo, con sus nombres; la busqueda, el sentido y la pagina llegan a la consulta")
    void modelos() throws Exception {
        UUID id = UUID.randomUUID();
        when(servicio.listModels(any())).thenReturn(new CatalogModelOverview(
                List.of(new CatalogModelOverview.Row(id, "Connex Spot", UUID.randomUUID(), "Tensiómetro",
                        "Welch Allyn", UUID.randomUUID(), "Hillrom", "INV-1", true)),
                1442, 1, 15));

        mockMvc.perform(get("/v1/api/models/overview").param("q", " connex ").param("orden", "desc")
                        .param("pagina", "1")
                        .with(jwt().authorities(new SimpleGrantedAuthority("equipment.read"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filas[0].id").value(id.toString()))
                .andExpect(jsonPath("$.filas[0].nombre").value("Connex Spot"))
                .andExpect(jsonPath("$.filas[0].tipo").value("Tensiómetro"))
                .andExpect(jsonPath("$.filas[0].marca").value("Welch Allyn"))
                .andExpect(jsonPath("$.filas[0].fabricante").value("Hillrom"))
                .andExpect(jsonPath("$.filas[0].invima").value("INV-1"))
                .andExpect(jsonPath("$.total").value(1442));

        ArgumentCaptor<CatalogModelOverviewQuery> consulta = ArgumentCaptor.forClass(CatalogModelOverviewQuery.class);
        verify(servicio).listModels(consulta.capture());
        assertThat(consulta.getValue()).isEqualTo(new CatalogModelOverviewQuery("connex", true, 1, 15));
    }

    @Test
    @DisplayName("los conteos de las pestanas, en una respuesta")
    void conteos() throws Exception {
        when(servicio.counts()).thenReturn(new CatalogCounts(247, 534, 530, 880, 1442, 452, 15));

        mockMvc.perform(get("/v1/api/catalog/counts")
                        .with(jwt().authorities(new SimpleGrantedAuthority("equipment.read"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipos").value(247))
                .andExpect(jsonPath("$.fabricantes").value(530))
                .andExpect(jsonPath("$.modelos").value(1442))
                .andExpect(jsonPath("$.patrones").value(15));
    }

    @Test
    @DisplayName("las cuatro rutas aparecen en el grupo de OpenAPI del modulo")
    void documentado() throws Exception {
        String docs = mockMvc.perform(get("/v3/api-docs/equipment"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(docs).contains(RUTA).contains("/v1/api/catalog/counts").contains("/v1/api/equipments/overview")
                .contains("/v1/api/models/overview");
    }

    @Test
    @DisplayName("los filtros de tipos, equipos y modelos llegan a su consulta (2026-12-06)")
    void filtros() throws Exception {
        UUID tipo = UUID.randomUUID();
        UUID marcaId = UUID.randomUUID();
        UUID fabricante = UUID.randomUUID();
        when(servicio.listTypes(any())).thenReturn(VACIO);
        when(servicio.listEquipments(any())).thenReturn(new CatalogEquipmentOverview(List.of(), 0, 0, 15));
        when(servicio.listModels(any())).thenReturn(new CatalogModelOverview(List.of(), 0, 0, 15));

        mockMvc.perform(get(RUTA).param("tecnologia", "Digital").param("conVerificacion", "false")
                        .param("conProtocolo", "true").param("retirados", "false")
                        .with(jwt().authorities(new SimpleGrantedAuthority("equipment.read"))))
                .andExpect(status().isOk());
        assertThat(consultaPedida())
                .isEqualTo(new EquipmentTypeOverviewQuery(null, false, "Digital", false, true, false, 0, 15));

        mockMvc.perform(get("/v1/api/equipments/overview").param("idTipo", tipo.toString())
                        .param("idMarca", marcaId.toString()).param("retirados", "true")
                        .with(jwt().authorities(new SimpleGrantedAuthority("equipment.read"))))
                .andExpect(status().isOk());
        ArgumentCaptor<CatalogEquipmentOverviewQuery> equipos =
                ArgumentCaptor.forClass(CatalogEquipmentOverviewQuery.class);
        verify(servicio).listEquipments(equipos.capture());
        assertThat(equipos.getValue())
                .isEqualTo(new CatalogEquipmentOverviewQuery(null, false, tipo, marcaId, true, 0, 15));

        mockMvc.perform(get("/v1/api/models/overview").param("idTipo", tipo.toString())
                        .param("idMarca", marcaId.toString()).param("idFabricante", fabricante.toString())
                        .param("conInvima", "false").param("retirados", "false")
                        .with(jwt().authorities(new SimpleGrantedAuthority("equipment.read"))))
                .andExpect(status().isOk());
        ArgumentCaptor<CatalogModelOverviewQuery> modelos = ArgumentCaptor.forClass(CatalogModelOverviewQuery.class);
        verify(servicio).listModels(modelos.capture());
        assertThat(modelos.getValue()).isEqualTo(
                new CatalogModelOverviewQuery(null, false, tipo, marcaId, fabricante, false, false, 0, 15));
    }
}

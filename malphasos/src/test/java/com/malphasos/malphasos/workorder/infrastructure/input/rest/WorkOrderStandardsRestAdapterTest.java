package com.malphasos.malphasos.workorder.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.client.infrastructure.input.security.ReadScopeResolver;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardNotFoundException;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.workorder.application.model.WorkOrderStandardsOffer;
import com.malphasos.malphasos.workorder.application.model.WorkOrderStandardsOffer.CatalogOffer;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderStandardsServicePort;
import com.malphasos.malphasos.workorder.application.services.workOrderStandards.commands.AssignWorkOrderStandardsCommand;
import com.malphasos.malphasos.workorder.domain.workOrderStandards.WorkOrderStandards;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Contrato HTTP de los patrones de una orden por tipo de equipo (V60). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WorkOrderStandardsRestAdapterTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private WorkOrderStandardsServicePort workOrderStandardsServicePort;
    @MockitoBean private ReadScopeResolver readScopeResolver;

    private final UUID orden = UUID.randomUUID();
    private final UUID tipo = UUID.randomUUID();
    private final UUID simulador = UUID.randomUUID();
    private final UUID deCalibracion = UUID.randomUUID();

    private String ruta() {
        return "/v1/api/work-orders/" + orden + "/equipment-types/" + tipo + "/reference-standards";
    }

    @Test
    @DisplayName("GET da una entrada por tipo con los identificadores de sus patrones, con el alcance de quien pide")
    void listar() throws Exception {
        when(readScopeResolver.scopeFor(any())).thenReturn(ReadScope.unrestricted());
        when(workOrderStandardsServicePort.standardsWithAdmittedOf(orden, ReadScope.unrestricted()))
                .thenReturn(List.of(new WorkOrderStandardsOffer(
                        WorkOrderStandards.rehydrate(orden, tipo, List.of(simulador)),
                        new CatalogOffer(Set.of(simulador, deCalibracion), List.of()))));

        mockMvc.perform(get("/v1/api/work-orders/" + orden + "/reference-standards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].idTipoEquipo").value(tipo.toString()))
                .andExpect(jsonPath("$[0].patrones[0]").value(simulador.toString()))
                .andExpect(jsonPath("$[0].admitidos.length()").value(2))
                .andExpect(jsonPath("$[0].admitidos").value(org.hamcrest.Matchers.containsInAnyOrder(
                        simulador.toString(), deCalibracion.toString())));
    }

    @Test
    @DisplayName("GET ordena lo admitido por identificador, y lo pide todo en una sola llamada con el alcance de quien pide")
    void admitidosOrdenadosYAcotados() throws Exception {
        ReadScope alcance = ReadScope.ofClients(Set.of(UUID.randomUUID()));
        UUID menor = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID mayor = UUID.fromString("ffffffff-0000-0000-0000-000000000001");
        when(readScopeResolver.scopeFor(any())).thenReturn(alcance);
        when(workOrderStandardsServicePort.standardsWithAdmittedOf(orden, alcance))
                .thenReturn(List.of(new WorkOrderStandardsOffer(WorkOrderStandards.empty(orden, tipo),
                        new CatalogOffer(Set.of(mayor, menor), List.of()))));

        mockMvc.perform(get("/v1/api/work-orders/" + orden + "/reference-standards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].admitidos[0]").value(menor.toString()))
                .andExpect(jsonPath("$[0].admitidos[1]").value(mayor.toString()));
        // Una llamada para todos los tipos: ni la lista por una parte ni lo admitido de cada tipo por otra.
        verify(workOrderStandardsServicePort).standardsWithAdmittedOf(orden, alcance);
        verify(workOrderStandardsServicePort, never()).standardsOf(any(), any());
        verify(workOrderStandardsServicePort, never()).offerFor(any(), any(), any());
    }

    @Test
    @DisplayName("PATCH lleva al servicio la orden y el tipo de la ruta y la lista del cuerpo")
    void asignar() throws Exception {
        when(workOrderStandardsServicePort.assign(any()))
                .thenReturn(WorkOrderStandards.rehydrate(orden, tipo, List.of(simulador)));
        when(workOrderStandardsServicePort.offerFor(eq(orden), eq(tipo), any()))
                .thenReturn(new CatalogOffer(Set.of(simulador, deCalibracion), List.of()));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patrones\": [\"" + simulador + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idTipoEquipo").value(tipo.toString()))
                .andExpect(jsonPath("$.patrones[0]").value(simulador.toString()))
                .andExpect(jsonPath("$.admitidos.length()").value(2))
                .andExpect(jsonPath("$.parametros.length()").value(0));

        ArgumentCaptor<AssignWorkOrderStandardsCommand> comando =
                ArgumentCaptor.forClass(AssignWorkOrderStandardsCommand.class);
        verify(workOrderStandardsServicePort).assign(comando.capture());
        assertThat(comando.getValue()).isEqualTo(new AssignWorkOrderStandardsCommand(orden, tipo, List.of(simulador)));
    }

    /** Dos parametros de una plantilla, declarados en este orden; el segundo admite dos patrones. */
    private List<WorkOrderStandardsOffer.ParameterOffer> dosParametros(UUID presion, UUID flujo, UUID mmHg,
            UUID menor, UUID mayor) {
        return List.of(
                new WorkOrderStandardsOffer.ParameterOffer(presion, "Presion no invasiva", mmHg, "mmHg", Set.of()),
                new WorkOrderStandardsOffer.ParameterOffer(flujo, "Flujo", UUID.randomUUID(), "L/min",
                        Set.of(mayor, menor)));
    }

    @Test
    @DisplayName("GET da los parametros de cada tipo en el orden recibido, con su unidad y lo admitido ordenado")
    void listarConParametros() throws Exception {
        UUID presion = UUID.fromString("ffffffff-0000-0000-0000-000000000002");
        UUID flujo = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID mmHg = UUID.randomUUID();
        UUID menor = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID mayor = UUID.fromString("ffffffff-0000-0000-0000-000000000001");
        when(readScopeResolver.scopeFor(any())).thenReturn(ReadScope.unrestricted());
        when(workOrderStandardsServicePort.standardsWithAdmittedOf(orden, ReadScope.unrestricted()))
                .thenReturn(List.of(new WorkOrderStandardsOffer(WorkOrderStandards.empty(orden, tipo),
                        new CatalogOffer(Set.of(menor, mayor), dosParametros(presion, flujo, mmHg, menor, mayor)))));

        // El orden de los parametros es el de la plantilla, no el de sus identificadores.
        mockMvc.perform(get("/v1/api/work-orders/" + orden + "/reference-standards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].parametros.length()").value(2))
                .andExpect(jsonPath("$[0].parametros[0].idParametro").value(presion.toString()))
                .andExpect(jsonPath("$[0].parametros[0].nombre").value("Presion no invasiva"))
                .andExpect(jsonPath("$[0].parametros[0].idUnidad").value(mmHg.toString()))
                .andExpect(jsonPath("$[0].parametros[0].unidad").value("mmHg"))
                .andExpect(jsonPath("$[0].parametros[0].admitidos.length()").value(0))
                .andExpect(jsonPath("$[0].parametros[1].idParametro").value(flujo.toString()))
                .andExpect(jsonPath("$[0].parametros[1].admitidos[0]").value(menor.toString()))
                .andExpect(jsonPath("$[0].parametros[1].admitidos[1]").value(mayor.toString()));
    }

    @Test
    @DisplayName("PATCH responde tambien con los parametros del tipo en esa orden")
    void asignarConParametros() throws Exception {
        UUID presion = UUID.randomUUID();
        UUID flujo = UUID.randomUUID();
        UUID mmHg = UUID.randomUUID();
        when(workOrderStandardsServicePort.assign(any()))
                .thenReturn(WorkOrderStandards.rehydrate(orden, tipo, List.of(simulador)));
        when(workOrderStandardsServicePort.offerFor(eq(orden), eq(tipo), any()))
                .thenReturn(new CatalogOffer(Set.of(simulador, deCalibracion),
                        dosParametros(presion, flujo, mmHg, simulador, deCalibracion)));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patrones\": [\"" + simulador + "\"]}"))
                .andExpect(status().isOk())
                // Los patrones son los que la asignacion devolvio, no los de la oferta.
                .andExpect(jsonPath("$.patrones[0]").value(simulador.toString()))
                .andExpect(jsonPath("$.parametros.length()").value(2))
                .andExpect(jsonPath("$.parametros[0].idParametro").value(presion.toString()))
                .andExpect(jsonPath("$.parametros[0].unidad").value("mmHg"))
                .andExpect(jsonPath("$.parametros[1].idParametro").value(flujo.toString()))
                .andExpect(jsonPath("$.parametros[1].admitidos.length()").value(2));
    }

    @Test
    @DisplayName("sin la lista responde 400 sin llegar al servicio")
    void sinLista() throws Exception {
        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        verify(workOrderStandardsServicePort, never()).assign(any());
    }

    @Test
    @DisplayName("GET de una orden fuera del alcance de quien pide responde 404, como la orden: no cuenta que calibra")
    void listarFueraDelAlcance() throws Exception {
        ReadScope deOtroCliente = ReadScope.ofClients(Set.of(UUID.randomUUID()));
        when(readScopeResolver.scopeFor(any())).thenReturn(deOtroCliente);
        // Sin restriccion la orden si existiria y traeria sus parametros: lo que da el 404 es el alcance.
        when(workOrderStandardsServicePort.standardsWithAdmittedOf(orden, ReadScope.unrestricted()))
                .thenReturn(List.of(new WorkOrderStandardsOffer(WorkOrderStandards.empty(orden, tipo),
                        new CatalogOffer(Set.of(), List.of(new WorkOrderStandardsOffer.ParameterOffer(UUID.randomUUID(),
                                "Presion", UUID.randomUUID(), "mmHg", Set.of()))))));
        when(workOrderStandardsServicePort.standardsWithAdmittedOf(orden, deOtroCliente))
                .thenThrow(new com.malphasos.malphasos.workorder.domain.exception.WorkOrderNotFoundException(orden));

        mockMvc.perform(get("/v1/api/work-orders/" + orden + "/reference-standards"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.parametros").doesNotExist());
    }

    @Test
    @DisplayName("un patron que no existe responde 404 con su propio codigo, y una orden ejecutada 409")
    void errores() throws Exception {
        when(workOrderStandardsServicePort.assign(any()))
                .thenThrow(new ReferenceStandardNotFoundException(simulador))
                .thenThrow(new IllegalStateException("No se puede cambiar los patrones en una orden ya ejecutada"));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("{\"patrones\": []}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_WORK_ORDER_014"));
        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("{\"patrones\": []}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_WORK_ORDER_003"));
    }
}

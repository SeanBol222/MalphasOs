package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.client.infrastructure.input.security.ReadScopeResolver;
import com.malphasos.malphasos.equipment.application.model.clientEquipment.ClientEquipmentUsage;
import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Lo que cita a una unidad (2026-12-05) se pide con el alcance de quien pregunta: la cuenta de un cliente solo ve el
 * uso de sus equipos. Ronda completa antes de la versión (2026-12-16): ninguna prueba fijaba el alcance de esta ruta.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ClientEquipmentUsageRestAdapterTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private ClientEquipmentServicePort clientEquipmentServicePort;
    @MockitoBean private ReadScopeResolver readScopeResolver;

    @Test
    @DisplayName("GET /usage lleva al servicio el alcance de quien pregunta, en las dos lecturas")
    void conElAlcanceDeQuienPregunta() throws Exception {
        UUID unidad = UUID.randomUUID();
        UUID modelo = UUID.randomUUID();
        ReadScope alcance = ReadScope.ofClients(Set.of(UUID.randomUUID()));
        when(readScopeResolver.scopeFor(any())).thenReturn(alcance);
        when(clientEquipmentServicePort.usageOf(unidad, alcance)).thenReturn(new ClientEquipmentUsage(0, 0, false));
        when(clientEquipmentServicePort.findById(unidad, alcance)).thenReturn(ClientEquipment.rehydrate(
                unidad, "S-1", modelo, UUID.randomUUID(), null, null, null, null, null, true));

        mockMvc.perform(get("/v1/api/client-equipments/" + unidad + "/usage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.corregible").value(true))
                .andExpect(jsonPath("$.idModelo").value(modelo.toString()));
        verify(clientEquipmentServicePort).usageOf(unidad, alcance);
        verify(clientEquipmentServicePort).findById(unidad, alcance);
    }
}

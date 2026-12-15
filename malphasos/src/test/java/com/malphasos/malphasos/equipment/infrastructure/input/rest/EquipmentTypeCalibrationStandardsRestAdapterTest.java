package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Contrato HTTP de los patrones de cada parámetro de la calibración de un tipo (V70): desde V75 solo se leen por el
 * tipo, y se fijan en {@code /calibration-templates/{id}/parameters/…}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EquipmentTypeCalibrationStandardsRestAdapterTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private CalibrationParameterStandardsServicePort servicePort;

    private final UUID tipo = UUID.randomUUID();
    private final UUID parametro = UUID.randomUUID();
    private final UUID pesas = UUID.randomUUID();

    @Test
    @DisplayName("GET da una entrada por parámetro con los identificadores de sus patrones")
    void listar() throws Exception {
        when(servicePort.standardsOf(tipo))
                .thenReturn(List.of(CalibrationParameterStandards.rehydrate(parametro, List.of(pesas))));

        mockMvc.perform(get("/v1/api/equipment-types/" + tipo + "/calibration-template/reference-standards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].idParametro").value(parametro.toString()))
                .andExpect(jsonPath("$[0].patrones[0]").value(pesas.toString()));
    }

    @Test
    @DisplayName("GET de un tipo que no se calibra es una lista vacía")
    void sinCalibracion() throws Exception {
        when(servicePort.standardsOf(tipo)).thenReturn(List.of());

        mockMvc.perform(get("/v1/api/equipment-types/" + tipo + "/calibration-template/reference-standards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    @DisplayName("PATCH por el tipo ya no existe (V75): no llega al servicio")
    void sinEscritura() throws Exception {
        mockMvc.perform(patch("/v1/api/equipment-types/" + tipo + "/calibration-parameters/" + parametro
                                + "/reference-standards")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"patrones\": []}"))
                .andExpect(status().is4xxClientError());

        verify(servicePort, never()).assign(any());
    }
}

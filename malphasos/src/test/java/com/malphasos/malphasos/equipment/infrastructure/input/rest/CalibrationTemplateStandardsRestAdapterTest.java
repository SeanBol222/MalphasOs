package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationParameterStandardsCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNotFoundException;
import java.util.List;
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

/** Contrato HTTP de los patrones de cada parámetro de una calibración (V70; por calibración desde V75). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CalibrationTemplateStandardsRestAdapterTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private CalibrationParameterStandardsServicePort servicePort;

    private final UUID calibracion = UUID.randomUUID();
    private final UUID parametro = UUID.randomUUID();
    private final UUID pesas = UUID.randomUUID();

    private String ruta() {
        return "/v1/api/calibration-templates/" + calibracion + "/parameters/" + parametro + "/reference-standards";
    }

    @Test
    @DisplayName("GET da una entrada por parámetro con los identificadores de sus patrones")
    void listar() throws Exception {
        when(servicePort.standardsOfCalibration(calibracion))
                .thenReturn(List.of(CalibrationParameterStandards.rehydrate(parametro, List.of(pesas))));

        mockMvc.perform(get("/v1/api/calibration-templates/" + calibracion + "/reference-standards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].idParametro").value(parametro.toString()))
                .andExpect(jsonPath("$[0].patrones[0]").value(pesas.toString()));
    }

    @Test
    @DisplayName("PATCH lleva al servicio la calibración y el parámetro de la ruta y la lista del cuerpo")
    void asignar() throws Exception {
        when(servicePort.assign(any()))
                .thenReturn(CalibrationParameterStandards.rehydrate(parametro, List.of(pesas)));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patrones\": [\"" + pesas + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patrones[0]").value(pesas.toString()));

        ArgumentCaptor<AssignCalibrationParameterStandardsCommand> comando =
                ArgumentCaptor.forClass(AssignCalibrationParameterStandardsCommand.class);
        verify(servicePort).assign(comando.capture());
        assertThat(comando.getValue())
                .isEqualTo(new AssignCalibrationParameterStandardsCommand(calibracion, parametro, List.of(pesas)));
    }

    @Test
    @DisplayName("sin la lista responde 400 sin llegar al servicio")
    void sinLista() throws Exception {
        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        verify(servicePort, never()).assign(any());
    }

    @Test
    @DisplayName("100 patrones llegan al servicio y 101 responden 400 sin llegar")
    void tope() throws Exception {
        when(servicePort.assign(any())).thenReturn(CalibrationParameterStandards.empty(parametro));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(conPatrones(100)))
                .andExpect(status().isOk());
        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(conPatrones(101)))
                .andExpect(status().isBadRequest());

        verify(servicePort, org.mockito.Mockito.times(1)).assign(any());
    }

    private static String conPatrones(int cuantos) {
        return "{\"patrones\": [" + java.util.stream.Stream.generate(() -> "\"" + UUID.randomUUID() + "\"")
                .limit(cuantos).collect(java.util.stream.Collectors.joining(",")) + "]}";
    }

    @Test
    @DisplayName("un parámetro que no es de la calibración responde 404 con ERR_EQUIPMENT_026")
    void parametroAjeno() throws Exception {
        when(servicePort.assign(any())).thenThrow(new CalibrationParameterNotFoundException(calibracion, parametro));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("{\"patrones\": []}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_026"));
    }

    @Test
    @DisplayName("una calibración que no existe responde 404 con ERR_EQUIPMENT_027, al leer y al escribir")
    void calibracionInexistente() throws Exception {
        when(servicePort.standardsOfCalibration(calibracion))
                .thenThrow(new CalibrationTemplateNotFoundException(calibracion));
        when(servicePort.assign(any())).thenThrow(new CalibrationTemplateNotFoundException(calibracion));

        mockMvc.perform(get("/v1/api/calibration-templates/" + calibracion + "/reference-standards"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_027"));
        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("{\"patrones\": []}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_027"));
    }
}

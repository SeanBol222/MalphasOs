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
import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateDetail;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import com.malphasos.malphasos.equipment.domain.exception.EquipmentTypeNotFoundException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.hamcrest.Matchers;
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
 * Contrato HTTP de la calibración de un tipo (V70): desde V75 solo se lee aquí, y se declara en
 * {@code /calibration-templates}. El reporte, la orden y la captura conocen el tipo y no la calibración.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EquipmentTypeCalibrationRestAdapterTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private CalibrationTemplateServicePort calibrationTemplateServicePort;

    private final UUID tipo = UUID.randomUUID();
    private final UUID calibracion = UUID.randomUUID();
    private final UUID unidad = UUID.randomUUID();
    private final UUID parametro = UUID.randomUUID();

    private String ruta() {
        return "/v1/api/equipment-types/" + tipo + "/calibration-template";
    }

    private CalibrationTemplateDetail detalle() {
        CalibrationTemplate plantilla = CalibrationTemplate.rehydrate(calibracion, "Báscula de piso",
                CalibrationFamily.BALANZAS, true, "Comparación directa", List.of(new CalibrationParameter(
                        parametro, "Masa", unidad, 1, true, List.of(new CalibrationTest(
                                UUID.randomUUID(), CalibrationShape.EXACTITUD, 1, null, List.of(new CalibrationPoint(
                                        UUID.randomUUID(), 1, new BigDecimal("100.000000"), null,
                                        new BigDecimal("0.500000"), true)))))),
                List.of(tipo));

        return new CalibrationTemplateDetail(plantilla,
                List.of(new CalibrationTemplateDetail.TypeRef(tipo, "Bascula", true)));
    }

    @Test
    @DisplayName("GET da la calibración del tipo, con su identidad y sus tipos, sin idTipoEquipo")
    void leer() throws Exception {
        when(calibrationTemplateServicePort.detailOfType(tipo)).thenReturn(detalle());

        mockMvc.perform(get(ruta()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(calibracion.toString()))
                .andExpect(jsonPath("$.nombre").value("Báscula de piso"))
                .andExpect(jsonPath("$.familia").value("BALANZAS"))
                .andExpect(jsonPath("$.activa").value(true))
                .andExpect(jsonPath("$.idTipoEquipo").doesNotExist())
                .andExpect(jsonPath("$.metodo").value("Comparación directa"))
                .andExpect(jsonPath("$.parametros[0].id").value(parametro.toString()))
                .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].valor").value(100))
                .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].emp").value(0.5))
                .andExpect(jsonPath("$.tipos[0].id").value(tipo.toString()));
    }

    @Test
    @DisplayName("GET de un tipo que no se calibra es 200 con la «sin declarar»: identidad, familia y método nulos,"
            + " activa en falso y listas vacías (regla 7)")
    void leerSinDeclarar() throws Exception {
        when(calibrationTemplateServicePort.detailOfType(tipo))
                .thenReturn(new CalibrationTemplateDetail(CalibrationTemplate.undeclared(), List.of()));

        mockMvc.perform(get(ruta()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.nombre").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.familia").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.metodo").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.activa").value(false))
                .andExpect(jsonPath("$.parametros").isEmpty())
                .andExpect(jsonPath("$.tipos").isEmpty());
    }

    @Test
    @DisplayName("GET de un tipo que no existe es 404 del tipo")
    void tipoInexistente() throws Exception {
        when(calibrationTemplateServicePort.detailOfType(tipo)).thenThrow(new EquipmentTypeNotFoundException(tipo));

        mockMvc.perform(get(ruta()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_003"));
    }

    @Test
    @DisplayName("PATCH por el tipo ya no existe (V75): no llega al servicio")
    void sinEscritura() throws Exception {
        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("{\"parametros\": []}"))
                .andExpect(status().isMethodNotAllowed());

        verify(calibrationTemplateServicePort, never()).declare(any());
    }
}

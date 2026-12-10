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
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.DeclareStandardUncertaintiesCommand;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardNotFoundException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import java.math.BigDecimal;
import java.time.LocalDate;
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

/** Contrato HTTP de las incertidumbres del certificado de un patrón (V70). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ReferenceStandardUncertaintiesRestAdapterTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private ReferenceStandardServicePort referenceStandardServicePort;

    private final UUID patron = UUID.randomUUID();
    private final UUID gramo = UUID.randomUUID();

    private String ruta() {
        return "/v1/api/reference-standards/" + patron + "/uncertainties";
    }

    private ReferenceStandard conIncertidumbres() {
        return ReferenceStandard.rehydrate(patron, "Pesas", null, "SN-1", "CAL-1", LocalDate.of(2027, 3, 31),
                ReferenceStandardSheet.VACIA, true,
                List.of(new StandardUncertainty(gramo, new BigDecimal("0.500000"), new BigDecimal("2.00"))));
    }

    @Test
    @DisplayName("GET del patrón trae sus incertidumbres, sin ceros de la escala de la base")
    void leer() throws Exception {
        when(referenceStandardServicePort.findById(patron)).thenReturn(conIncertidumbres());

        mockMvc.perform(get("/v1/api/reference-standards/" + patron))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incertidumbres[0].idUnidad").value(gramo.toString()))
                .andExpect(jsonPath("$.incertidumbres[0].incertidumbre").value(0.5))
                .andExpect(jsonPath("$.incertidumbres[0].factorCobertura").value(2));
    }

    @Test
    @DisplayName("un patrón sin incertidumbres trae la lista vacía, no nula")
    void leerVacia() throws Exception {
        when(referenceStandardServicePort.findById(patron)).thenReturn(ReferenceStandard.rehydrate(
                patron, "Pesas", null, "SN-1", "CAL-1", LocalDate.of(2027, 3, 31), ReferenceStandardSheet.VACIA, true, List.of()));

        mockMvc.perform(get("/v1/api/reference-standards/" + patron))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incertidumbres").isEmpty());
    }

    @Test
    @DisplayName("PATCH lleva al servicio el patrón de la ruta y la lista del cuerpo, con k = 2 si no se dice")
    void declarar() throws Exception {
        when(referenceStandardServicePort.declareUncertainties(any())).thenReturn(conIncertidumbres());

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(
                        "{\"incertidumbres\": [{\"idUnidad\": \"" + gramo + "\", \"incertidumbre\": 0.5},"
                                + " {\"idUnidad\": \"" + UUID.randomUUID() + "\", \"incertidumbre\": 1,"
                                + " \"factorCobertura\": 2.05}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incertidumbres[0].incertidumbre").value(0.5));

        ArgumentCaptor<DeclareStandardUncertaintiesCommand> comando =
                ArgumentCaptor.forClass(DeclareStandardUncertaintiesCommand.class);
        verify(referenceStandardServicePort).declareUncertainties(comando.capture());
        assertThat(comando.getValue().id()).isEqualTo(patron);
        assertThat(comando.getValue().incertidumbres()).hasSize(2);
        assertThat(comando.getValue().incertidumbres().get(0).idUnidad()).isEqualTo(gramo);
        assertThat(comando.getValue().incertidumbres().get(0).factorCobertura()).isEqualByComparingTo("2");
        assertThat(comando.getValue().incertidumbres().get(1).factorCobertura()).isEqualByComparingTo("2.05");
    }

    @Test
    @DisplayName("sin la lista, sin la unidad o sin el valor responde 400 sin llegar al servicio")
    void cuerpoIncompleto() throws Exception {
        for (String cuerpo : List.of(
                "{}",
                "{\"incertidumbres\": [{\"incertidumbre\": 1}]}",
                "{\"incertidumbres\": [{\"idUnidad\": \"" + gramo + "\"}]}")) {
            mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                    .andExpect(status().isBadRequest());
        }

        verify(referenceStandardServicePort, never()).declareUncertainties(any());
    }

    private static String conIncertidumbres(int cuantas) {
        return "{\"incertidumbres\": [" + java.util.stream.Stream.generate(
                        () -> "{\"idUnidad\": \"" + UUID.randomUUID() + "\", \"incertidumbre\": 1}")
                .limit(cuantas).collect(java.util.stream.Collectors.joining(",")) + "]}";
    }

    @Test
    @DisplayName("50 incertidumbres llegan al servicio y 51 responden 400 sin llegar")
    void tope() throws Exception {
        when(referenceStandardServicePort.declareUncertainties(any())).thenReturn(conIncertidumbres());

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(conIncertidumbres(50)))
                .andExpect(status().isOk());
        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(conIncertidumbres(51)))
                .andExpect(status().isBadRequest());

        verify(referenceStandardServicePort, org.mockito.Mockito.times(1)).declareUncertainties(any());
    }

    @Test
    @DisplayName("un patrón que no existe responde 404 con el código del patrón")
    void patronInexistente() throws Exception {
        when(referenceStandardServicePort.declareUncertainties(any()))
                .thenThrow(new ReferenceStandardNotFoundException(patron));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("{\"incertidumbres\": []}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_017"));
    }

    @Test
    @DisplayName("una unidad que no existe responde 404 con el código de la unidad")
    void unidadInexistente() throws Exception {
        when(referenceStandardServicePort.declareUncertainties(any()))
                .thenThrow(new MeasurementUnitNotFoundException(gramo));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("{\"incertidumbres\": []}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_012"));
    }

    @Test
    @DisplayName("una regla del agregado responde 400 con el código de datos inválidos")
    void reglaDelAgregado() throws Exception {
        when(referenceStandardServicePort.declareUncertainties(any()))
                .thenThrow(new IllegalArgumentException("La incertidumbre de un certificado es mayor que cero"));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("{\"incertidumbres\": []}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_007"));
    }
}

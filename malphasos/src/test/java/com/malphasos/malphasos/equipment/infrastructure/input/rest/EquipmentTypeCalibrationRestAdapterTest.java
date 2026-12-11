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
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.DeclareCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.EquipmentTypeNotFoundException;
import java.math.BigDecimal;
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

/** Contrato HTTP de la plantilla de calibración de un tipo (V70). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EquipmentTypeCalibrationRestAdapterTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private CalibrationTemplateServicePort calibrationTemplateServicePort;

    private final UUID tipo = UUID.randomUUID();
    private final UUID unidad = UUID.randomUUID();
    private final UUID parametro = UUID.randomUUID();

    private String ruta() {
        return "/v1/api/equipment-types/" + tipo + "/calibration-template";
    }

    private CalibrationTemplate plantilla() {
        return CalibrationTemplate.rehydrate(tipo, "Comparación directa", List.of(new CalibrationParameter(
                parametro, "Masa", unidad, 1, true, List.of(new CalibrationTest(
                        UUID.randomUUID(), CalibrationShape.EXACTITUD, 1, null, List.of(new CalibrationPoint(
                                UUID.randomUUID(), 1, new BigDecimal("100.000000"), null,
                                new BigDecimal("0.500000"), true)))))));
    }

    private static final String CUERPO = """
            {
              "metodo": "Comparación directa",
              "parametros": [{
                "id": "%s",
                "nombre": "Masa",
                "idUnidad": "%s",
                "resolucionEnCero": true,
                "pruebas": [
                  {"forma": "EXACTITUD", "puntos": [{"valor": 100, "emp": 0.5, "empInterpolado": true}]},
                  {"forma": "POSICIONES", "carga": 50, "puntos": [
                    {"posicion": "Centro", "emp": 0.1}, {"posicion": "Borde", "emp": 0.1}]},
                  {"forma": "REPETIBILIDAD", "repeticiones": 10, "puntos": [{"valor": 100, "emp": 0.2}]}
                ]
              }]
            }
            """;

    @Test
    @DisplayName("GET da la plantilla con sus niveles y los números sin ceros de la escala de la base")
    void leer() throws Exception {
        when(calibrationTemplateServicePort.templateOf(tipo)).thenReturn(plantilla());

        mockMvc.perform(get(ruta()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idTipoEquipo").value(tipo.toString()))
                .andExpect(jsonPath("$.metodo").value("Comparación directa"))
                .andExpect(jsonPath("$.parametros[0].id").value(parametro.toString()))
                .andExpect(jsonPath("$.parametros[0].idUnidad").value(unidad.toString()))
                .andExpect(jsonPath("$.parametros[0].resolucionEnCero").value(true))
                .andExpect(jsonPath("$.parametros[0].pruebas[0].forma").value("EXACTITUD"))
                .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].valor").value(100))
                .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].emp").value(0.5))
                .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].empInterpolado").value(true));
    }

    @Test
    @DisplayName("GET de un tipo que no se calibra es 200 con una plantilla vacía")
    void leerVacia() throws Exception {
        when(calibrationTemplateServicePort.templateOf(tipo)).thenReturn(CalibrationTemplate.empty(tipo));

        mockMvc.perform(get(ruta()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metodo").doesNotExist())
                .andExpect(jsonPath("$.parametros").isEmpty());
    }

    @Test
    @DisplayName("GET de un tipo que no existe es 404 del tipo")
    void tipoInexistente() throws Exception {
        when(calibrationTemplateServicePort.templateOf(tipo)).thenThrow(new EquipmentTypeNotFoundException(tipo));

        mockMvc.perform(get(ruta()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_003"));
    }

    @Test
    @DisplayName("PATCH lleva al servicio el tipo de la ruta y la plantilla del cuerpo, nivel por nivel")
    void declarar() throws Exception {
        when(calibrationTemplateServicePort.declare(any())).thenReturn(plantilla());

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(CUERPO.formatted(parametro, unidad)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parametros[0].nombre").value("Masa"));

        ArgumentCaptor<DeclareCalibrationTemplateCommand> comando =
                ArgumentCaptor.forClass(DeclareCalibrationTemplateCommand.class);
        verify(calibrationTemplateServicePort).declare(comando.capture());
        assertThat(comando.getValue().idTipoEquipo()).isEqualTo(tipo);
        assertThat(comando.getValue().metodo()).isEqualTo("Comparación directa");
        ParameterDraft masa = comando.getValue().parametros().getFirst();
        assertThat(masa.id()).isEqualTo(parametro);
        assertThat(masa.idUnidad()).isEqualTo(unidad);
        assertThat(masa.resolucionEnCero()).isTrue();
        assertThat(masa.pruebas()).extracting(TestDraft::forma)
                .containsExactly(CalibrationShape.EXACTITUD, CalibrationShape.POSICIONES, CalibrationShape.REPETIBILIDAD);
        assertThat(masa.pruebas().get(1).carga()).isEqualByComparingTo("50");
        assertThat(masa.pruebas().get(2).repeticiones()).isEqualTo(10);
        PointDraft punto = masa.pruebas().getFirst().puntos().getFirst();
        assertThat(punto.valor()).isEqualByComparingTo("100");
        assertThat(punto.emp()).isEqualByComparingTo("0.5");
        assertThat(punto.empInterpolado()).isTrue();
        assertThat(masa.pruebas().get(1).puntos()).extracting(PointDraft::posicion).containsExactly("Centro", "Borde");
    }

    @Test
    @DisplayName("PATCH de un punto sin valor ni posición llega al servicio como un punto libre, y GET lo da con el valor"
            + " nulo (V71)")
    void puntoLibre() throws Exception {
        CalibrationTemplate conLibre = CalibrationTemplate.rehydrate(tipo, "Comparación directa", List.of(
                new CalibrationParameter(parametro, "Temperatura", unidad, 1, false, List.of(new CalibrationTest(
                        UUID.randomUUID(), CalibrationShape.EXACTITUD, 1, null, List.of(new CalibrationPoint(
                                UUID.randomUUID(), 1, null, null, new BigDecimal("1.000000"), false)))))));
        when(calibrationTemplateServicePort.declare(any())).thenReturn(conLibre);

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"metodo": "Comparación directa", "parametros": [{"nombre": "Temperatura", "idUnidad": "%s",
                          "pruebas": [{"forma": "EXACTITUD", "puntos": [{"emp": 1}]}]}]}
                        """.formatted(unidad)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].valor").value(
                        org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].posicion").value(
                        org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].emp").value(1));

        ArgumentCaptor<DeclareCalibrationTemplateCommand> comando =
                ArgumentCaptor.forClass(DeclareCalibrationTemplateCommand.class);
        verify(calibrationTemplateServicePort).declare(comando.capture());
        PointDraft punto = comando.getValue().parametros().getFirst().pruebas().getFirst().puntos().getFirst();
        assertThat(punto.valor()).isNull();
        assertThat(punto.posicion()).isNull();
        assertThat(punto.emp()).isEqualByComparingTo("1");
    }

    @Test
    @DisplayName("PATCH con la lista vacía llega al servicio como retirar")
    void retirar() throws Exception {
        when(calibrationTemplateServicePort.declare(any())).thenReturn(CalibrationTemplate.empty(tipo));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("{\"parametros\": []}"))
                .andExpect(status().isOk());

        ArgumentCaptor<DeclareCalibrationTemplateCommand> comando =
                ArgumentCaptor.forClass(DeclareCalibrationTemplateCommand.class);
        verify(calibrationTemplateServicePort).declare(comando.capture());
        assertThat(comando.getValue().parametros()).isEmpty();
    }

    @Test
    @DisplayName("sin la lista de parámetros responde 400 sin llegar al servicio")
    void sinLista() throws Exception {
        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content("{\"metodo\": \"M\"}"))
                .andExpect(status().isBadRequest());

        verify(calibrationTemplateServicePort, never()).declare(any());
    }

    @Test
    @DisplayName("un parámetro sin pruebas, o con la lista vacía, responde 400 sin llegar al servicio")
    void parametroSinPruebas() throws Exception {
        for (String pruebas : List.of("\"pruebas\": []", "\"x\": 1")) {
            String cuerpo = "{\"metodo\": \"M\", \"parametros\": [{\"nombre\": \"Masa\", \"idUnidad\": \"" + unidad
                    + "\", " + pruebas + "}]}";

            mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                    .andExpect(status().isBadRequest());
        }

        verify(calibrationTemplateServicePort, never()).declare(any());
    }

    private String unParametro(String nombre, int puntos) {
        String lista = java.util.stream.IntStream.rangeClosed(1, puntos)
                .mapToObj(i -> "{\"valor\": " + i + ", \"emp\": 1}")
                .collect(java.util.stream.Collectors.joining(","));

        return "{\"nombre\": \"" + nombre + "\", \"idUnidad\": \"" + unidad + "\", \"pruebas\":"
                + " [{\"forma\": \"EXACTITUD\", \"puntos\": [" + lista + "]}]}";
    }

    @Test
    @DisplayName("una prueba sin puntos, con la lista vacía o sin ella, responde 400 sin llegar al servicio")
    void pruebaSinPuntos() throws Exception {
        for (String puntos : List.of("\"puntos\": []", "\"x\": 1")) {
            String cuerpo = "{\"metodo\": \"M\", \"parametros\": [{\"nombre\": \"Masa\", \"idUnidad\": \"" + unidad
                    + "\", \"pruebas\": [{\"forma\": \"EXACTITUD\", " + puntos + "}]}]}";

            mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                    .andExpect(status().isBadRequest());
        }

        verify(calibrationTemplateServicePort, never()).declare(any());
    }

    @Test
    @DisplayName("los topes de tamaño: 201 puntos, 51 parámetros, un nombre o un método largos responden 400")
    void topes() throws Exception {
        String cincuentaYUno = java.util.stream.IntStream.rangeClosed(1, 51)
                .mapToObj(i -> unParametro("P" + i, 1)).collect(java.util.stream.Collectors.joining(","));

        for (String cuerpo : List.of(
                "{\"metodo\": \"M\", \"parametros\": [" + unParametro("Masa", 201) + "]}",
                "{\"metodo\": \"M\", \"parametros\": [" + cincuentaYUno + "]}",
                "{\"metodo\": \"" + "m".repeat(2001) + "\", \"parametros\": [" + unParametro("Masa", 1) + "]}",
                "{\"metodo\": \"M\", \"parametros\": [" + unParametro("n".repeat(81), 1) + "]}")) {
            mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                    .andExpect(status().isBadRequest());
        }

        verify(calibrationTemplateServicePort, never()).declare(any());
    }

    @Test
    @DisplayName("el nombre de una posición de 61 caracteres y cuatro pruebas en un parámetro responden 400 sin llegar al servicio")
    void topesDeLaPosicionYDeLasPruebas() throws Exception {
        String posiciones = "{\"forma\": \"POSICIONES\", \"carga\": 10, \"puntos\": ["
                + "{\"posicion\": \"" + "p".repeat(61) + "\", \"emp\": 1}, {\"posicion\": \"Centro\", \"emp\": 1}]}";
        String exactitud = "{\"forma\": \"EXACTITUD\", \"puntos\": [{\"valor\": 1, \"emp\": 1}]}";
        String cuatro = String.join(",", exactitud, exactitud, exactitud, exactitud);

        for (String pruebas : List.of(posiciones, cuatro)) {
            String cuerpo = "{\"metodo\": \"M\", \"parametros\": [{\"nombre\": \"Masa\", \"idUnidad\": \""
                    + unidad + "\", \"pruebas\": [" + pruebas + "]}]}";

            mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                    .andExpect(status().isBadRequest());
        }

        verify(calibrationTemplateServicePort, never()).declare(any());
    }

    @Test
    @DisplayName("en el tope exacto —200 puntos, 50 parámetros— la petición llega al servicio")
    void enElTope() throws Exception {
        when(calibrationTemplateServicePort.declare(any())).thenReturn(plantilla());
        String cincuenta = java.util.stream.IntStream.rangeClosed(1, 50)
                .mapToObj(i -> unParametro("P" + i, i == 1 ? 200 : 1))
                .collect(java.util.stream.Collectors.joining(","));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"metodo\": \"M\", \"parametros\": [" + cincuenta + "]}"))
                .andExpect(status().isOk());

        verify(calibrationTemplateServicePort).declare(any());
    }

    @Test
    @DisplayName("una forma que no es de las tres responde 400 sin llegar al servicio")
    void formaDesconocida() throws Exception {
        String cuerpo = CUERPO.formatted(parametro, unidad).replace("EXACTITUD", "LINEALIDAD");

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isBadRequest());

        verify(calibrationTemplateServicePort, never()).declare(any());
    }

    @Test
    @DisplayName("un parámetro que no es de la plantilla responde 404 con su propio código")
    void parametroAjeno() throws Exception {
        when(calibrationTemplateServicePort.declare(any()))
                .thenThrow(new CalibrationParameterNotFoundException(tipo, parametro));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(CUERPO.formatted(parametro, unidad)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_026"));
    }

    @Test
    @DisplayName("una regla del agregado responde 400 con el código de datos inválidos y su mensaje")
    void reglaDelAgregado() throws Exception {
        when(calibrationTemplateServicePort.declare(any()))
                .thenThrow(new IllegalArgumentException("La prueba de posiciones necesita una carga"));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(CUERPO.formatted(parametro, unidad)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_007"));
    }
}

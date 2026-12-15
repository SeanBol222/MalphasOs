package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateDetail;
import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateSummary;
import com.malphasos.malphasos.equipment.application.model.calibration.EquipmentTypeForCalibration;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationTemplateTypesCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CopyCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CreateCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.DeclareCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.RetireCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNameTakenException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateTypeInOpenReportsException;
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

/** Contrato HTTP de las calibraciones del catálogo (V75): se definen una vez y se les asocian tipos. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CalibrationTemplateRestAdapterTest {

    private static final String RAIZ = "/v1/api/calibration-templates";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private CalibrationTemplateServicePort calibrationTemplateServicePort;

    private final UUID id = UUID.randomUUID();
    private final UUID tipo = UUID.randomUUID();
    private final UUID unidad = UUID.randomUUID();
    private final UUID parametro = UUID.randomUUID();

    private String ruta() {
        return RAIZ + "/" + id;
    }

    private CalibrationTemplate plantilla() {
        return CalibrationTemplate.rehydrate(id, "Báscula de piso", CalibrationFamily.BALANZAS, true,
                "Comparación directa", List.of(new CalibrationParameter(
                        parametro, "Masa", unidad, 1, true, List.of(new CalibrationTest(
                                UUID.randomUUID(), CalibrationShape.EXACTITUD, 1, null, List.of(new CalibrationPoint(
                                        UUID.randomUUID(), 1, new BigDecimal("100.000000"), null,
                                        new BigDecimal("0.500000"), true)))))),
                List.of(tipo));
    }

    private CalibrationTemplateDetail detalle(CalibrationTemplate plantilla) {
        return new CalibrationTemplateDetail(plantilla, plantilla.getTipos().stream()
                .map(id -> new CalibrationTemplateDetail.TypeRef(id, "Bascula", true)).toList());
    }

    private static final String CUERPO = """
            {
              "nombre": "Báscula de piso",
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

    private String unaMasa() {
        return "{\"nombre\": \"Masa\", \"idUnidad\": \"" + unidad + "\", \"pruebas\":"
                + " [{\"forma\": \"EXACTITUD\", \"puntos\": [{\"valor\": 1, \"emp\": 1}]}]}";
    }

    @Test
    @DisplayName("GET de la lista da cada calibración con su familia, sus parámetros con el símbolo, sus tipos y"
            + " cuántos patrones")
    void lista() throws Exception {
        when(calibrationTemplateServicePort.list()).thenReturn(List.of(new CalibrationTemplateSummary(id,
                "Báscula de piso", CalibrationFamily.BALANZAS,
                List.of(new CalibrationTemplateSummary.ParameterRef("Masa", "kg")),
                List.of(new CalibrationTemplateSummary.TypeName(tipo, "Bascula")), 3)));

        mockMvc.perform(get(RAIZ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.toString()))
                .andExpect(jsonPath("$[0].nombre").value("Báscula de piso"))
                .andExpect(jsonPath("$[0].familia").value("BALANZAS"))
                .andExpect(jsonPath("$[0].parametros[0].nombre").value("Masa"))
                .andExpect(jsonPath("$[0].parametros[0].unidad").value("kg"))
                .andExpect(jsonPath("$[0].tipos[0].id").value(tipo.toString()))
                .andExpect(jsonPath("$[0].tipos[0].nombre").value("Bascula"))
                .andExpect(jsonPath("$[0].patrones").value(3));
    }

    @Test
    @DisplayName("GET de una da su identidad, familia, estado, método, niveles y tipos, sin idTipoEquipo, y los"
            + " números sin los ceros de la escala de la base")
    void leer() throws Exception {
        when(calibrationTemplateServicePort.get(id)).thenReturn(detalle(plantilla()));

        mockMvc.perform(get(ruta()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.nombre").value("Báscula de piso"))
                .andExpect(jsonPath("$.familia").value("BALANZAS"))
                .andExpect(jsonPath("$.activa").value(true))
                .andExpect(jsonPath("$.idTipoEquipo").doesNotExist())
                .andExpect(jsonPath("$.metodo").value("Comparación directa"))
                .andExpect(jsonPath("$.parametros[0].id").value(parametro.toString()))
                .andExpect(jsonPath("$.parametros[0].idUnidad").value(unidad.toString()))
                .andExpect(jsonPath("$.parametros[0].resolucionEnCero").value(true))
                .andExpect(jsonPath("$.parametros[0].pruebas[0].forma").value("EXACTITUD"))
                .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].valor").value(100))
                .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].emp").value(0.5))
                .andExpect(jsonPath("$.parametros[0].pruebas[0].puntos[0].empInterpolado").value(true))
                .andExpect(jsonPath("$.tipos[0].id").value(tipo.toString()))
                .andExpect(jsonPath("$.tipos[0].nombre").value("Bascula"))
                .andExpect(jsonPath("$.tipos[0].activo").value(true));
    }

    @Test
    @DisplayName("GET de una retirada es 200 con activa en falso")
    void leerRetirada() throws Exception {
        CalibrationTemplate retirada = plantilla();
        retirada.retire();
        when(calibrationTemplateServicePort.get(id)).thenReturn(detalle(retirada));

        mockMvc.perform(get(ruta()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activa").value(false))
                .andExpect(jsonPath("$.tipos").isEmpty());
    }

    @Test
    @DisplayName("GET de una que no existe es 404 con ERR_EQUIPMENT_027")
    void leerInexistente() throws Exception {
        when(calibrationTemplateServicePort.get(id)).thenThrow(new CalibrationTemplateNotFoundException(id));

        mockMvc.perform(get(ruta()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_027"));
    }

    @Test
    @DisplayName("POST crea: lleva nombre, familia, método y parámetros al servicio y responde 201")
    void crear() throws Exception {
        when(calibrationTemplateServicePort.create(any())).thenReturn(detalle(plantilla()));

        mockMvc.perform(post(RAIZ).contentType(MediaType.APPLICATION_JSON).content("""
                        {"nombre": "Báscula de piso", "familia": "BALANZAS", "metodo": "Comparación directa",
                         "parametros": [%s]}
                        """.formatted(unaMasa())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()));

        ArgumentCaptor<CreateCalibrationTemplateCommand> comando =
                ArgumentCaptor.forClass(CreateCalibrationTemplateCommand.class);
        verify(calibrationTemplateServicePort).create(comando.capture());
        assertThat(comando.getValue().nombre()).isEqualTo("Báscula de piso");
        assertThat(comando.getValue().familia()).isEqualTo(CalibrationFamily.BALANZAS);
        assertThat(comando.getValue().metodo()).isEqualTo("Comparación directa");
        assertThat(comando.getValue().parametros()).singleElement()
                .satisfies(masa -> assertThat(masa.idUnidad()).isEqualTo(unidad));
    }

    @Test
    @DisplayName("POST sin familia, con una que no existe, sin parámetros o con la lista vacía responde 400 sin llegar"
            + " al servicio")
    void crearInvalido() throws Exception {
        for (String cuerpo : List.of(
                "{\"nombre\": \"B\", \"metodo\": \"M\", \"parametros\": [" + unaMasa() + "]}",
                "{\"nombre\": \"B\", \"familia\": \"PRESION\", \"metodo\": \"M\", \"parametros\": [" + unaMasa() + "]}",
                "{\"nombre\": \"B\", \"familia\": \"BALANZAS\", \"metodo\": \"M\"}",
                "{\"nombre\": \"B\", \"familia\": \"BALANZAS\", \"metodo\": \"M\", \"parametros\": []}",
                "{\"nombre\": \"" + "n".repeat(121) + "\", \"familia\": \"BALANZAS\", \"metodo\": \"M\","
                        + " \"parametros\": [" + unaMasa() + "]}")) {
            mockMvc.perform(post(RAIZ).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                    .andExpect(status().isBadRequest());
        }

        verify(calibrationTemplateServicePort, never()).create(any());
    }

    @Test
    @DisplayName("POST con un nombre que tiene otra vigente es 409 con ERR_EQUIPMENT_028")
    void crearNombreTomado() throws Exception {
        when(calibrationTemplateServicePort.create(any()))
                .thenThrow(new CalibrationTemplateNameTakenException("Báscula de piso"));

        mockMvc.perform(post(RAIZ).contentType(MediaType.APPLICATION_JSON).content("""
                        {"nombre": "Báscula de piso", "familia": "BALANZAS", "metodo": "M", "parametros": [%s]}
                        """.formatted(unaMasa())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_028"));
    }

    @Test
    @DisplayName("PATCH con la lista de parámetros vacía responde 400 sin llegar al servicio: ya no retira")
    void declararVacia() throws Exception {
        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\": \"B\", \"metodo\": \"M\", \"parametros\": []}"))
                .andExpect(status().isBadRequest());

        verify(calibrationTemplateServicePort, never()).declare(any());
    }

    @Test
    @DisplayName("PATCH no cambia la familia: el campo no existe en el cuerpo y, si llega, no viaja al servicio")
    void declararSinFamilia() throws Exception {
        when(calibrationTemplateServicePort.declare(any())).thenReturn(detalle(plantilla()));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON)
                        .content(CUERPO.formatted(parametro, unidad).replaceFirst("\\{", "{\"familia\": \"TERMOMETRIA\",")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.familia").value("BALANZAS"));

        assertThat(DeclareCalibrationTemplateCommand.class.getRecordComponents())
                .extracting(java.lang.reflect.RecordComponent::getName)
                .containsExactly("idPlantilla", "nombre", "metodo", "parametros");
    }

    @Test
    @DisplayName("PATCH de una retirada responde 400 con el código de datos inválidos")
    void declararRetirada() throws Exception {
        when(calibrationTemplateServicePort.declare(any())).thenThrow(
                new IllegalArgumentException("La calibración «Báscula de piso» está retirada: no se cambia"));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(CUERPO.formatted(parametro, unidad)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_007"));
    }

    @Test
    @DisplayName("PATCH con un nombre que tiene otra vigente es 409 con ERR_EQUIPMENT_028")
    void declararNombreTomado() throws Exception {
        when(calibrationTemplateServicePort.declare(any()))
                .thenThrow(new CalibrationTemplateNameTakenException("Báscula de piso"));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(CUERPO.formatted(parametro, unidad)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_028"));
    }

    @Test
    @DisplayName("PATCH de una que no existe es 404 con ERR_EQUIPMENT_027")
    void declararInexistente() throws Exception {
        when(calibrationTemplateServicePort.declare(any())).thenThrow(new CalibrationTemplateNotFoundException(id));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(CUERPO.formatted(parametro, unidad)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_027"));
    }

    @Test
    @DisplayName("DELETE retira y responde 204")
    void retirar() throws Exception {
        mockMvc.perform(delete(ruta())).andExpect(status().isNoContent());

        verify(calibrationTemplateServicePort).retire(new RetireCalibrationTemplateCommand(id));
    }

    @Test
    @DisplayName("DELETE con borradores con datos en un tipo es 409 con ERR_EQUIPMENT_029 y el mensaje del tipo")
    void retirarConBorradores() throws Exception {
        org.mockito.Mockito.doThrow(new CalibrationTemplateTypeInOpenReportsException("Bascula", 2))
                .when(calibrationTemplateServicePort).retire(any());

        mockMvc.perform(delete(ruta()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_029"))
                .andExpect(jsonPath("$.details[0]").value(org.hamcrest.Matchers.containsString("«Bascula» tiene 2")));
    }

    @Test
    @DisplayName("DELETE de una que no existe es 404 con ERR_EQUIPMENT_027")
    void retirarInexistente() throws Exception {
        org.mockito.Mockito.doThrow(new CalibrationTemplateNotFoundException(id))
                .when(calibrationTemplateServicePort).retire(any());

        mockMvc.perform(delete(ruta()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_027"));
    }

    @Test
    @DisplayName("POST de una copia lleva el nombre al servicio y responde 201 con la copia")
    void duplicar() throws Exception {
        when(calibrationTemplateServicePort.copy(any())).thenReturn(detalle(plantilla()));

        mockMvc.perform(post(ruta() + "/copies").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\": \"Gramera\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.familia").value("BALANZAS"));

        verify(calibrationTemplateServicePort).copy(new CopyCalibrationTemplateCommand(id, "Gramera"));
    }

    @Test
    @DisplayName("POST de una copia con un nombre tomado es 409 con ERR_EQUIPMENT_028; con uno largo, 400")
    void duplicarNombre() throws Exception {
        when(calibrationTemplateServicePort.copy(any())).thenThrow(new CalibrationTemplateNameTakenException("B"));

        mockMvc.perform(post(ruta() + "/copies").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\": \"B\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_028"));
        mockMvc.perform(post(ruta() + "/copies").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\": \"" + "n".repeat(121) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PATCH de los tipos lleva la lista entera al servicio y responde la calibración")
    void asociarTipos() throws Exception {
        UUID otro = UUID.randomUUID();
        when(calibrationTemplateServicePort.assignTypes(any())).thenReturn(detalle(plantilla()));

        mockMvc.perform(patch(ruta() + "/equipment-types").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipos\": [\"" + tipo + "\", \"" + otro + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipos[0].id").value(tipo.toString()));

        verify(calibrationTemplateServicePort).assignTypes(
                new AssignCalibrationTemplateTypesCommand(id, List.of(tipo, otro)));
    }

    @Test
    @DisplayName("PATCH de los tipos: la lista vacía llega al servicio; sin lista, con un nulo o con 501 es 400")
    void asociarTiposLimites() throws Exception {
        when(calibrationTemplateServicePort.assignTypes(any())).thenReturn(detalle(plantilla()));
        mockMvc.perform(patch(ruta() + "/equipment-types").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipos\": []}"))
                .andExpect(status().isOk());
        verify(calibrationTemplateServicePort).assignTypes(new AssignCalibrationTemplateTypesCommand(id, List.of()));

        String quinientosUno = java.util.stream.Stream.generate(() -> "\"" + UUID.randomUUID() + "\"").limit(501)
                .collect(java.util.stream.Collectors.joining(","));
        for (String cuerpo : List.of("{}", "{\"tipos\": [null]}", "{\"tipos\": [" + quinientosUno + "]}")) {
            mockMvc.perform(patch(ruta() + "/equipment-types").contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                    .andExpect(status().isBadRequest());
        }
        verify(calibrationTemplateServicePort, org.mockito.Mockito.times(1)).assignTypes(any());
    }

    @Test
    @DisplayName("PATCH de los tipos con borradores con datos es 409 ERR_EQUIPMENT_029; con un tipo que no existe,"
            + " 404 del tipo")
    void asociarTiposErrores() throws Exception {
        when(calibrationTemplateServicePort.assignTypes(any()))
                .thenThrow(new CalibrationTemplateTypeInOpenReportsException("Bascula", 1))
                .thenThrow(new EquipmentTypeNotFoundException(tipo));

        mockMvc.perform(patch(ruta() + "/equipment-types").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipos\": [\"" + tipo + "\"]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_029"));
        mockMvc.perform(patch(ruta() + "/equipment-types").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipos\": [\"" + tipo + "\"]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_003"));
    }

    @Test
    @DisplayName("GET de los tipos para asociar da cada uno con su calibración —o nula— y sus borradores con datos")
    void tiposParaAsociar() throws Exception {
        UUID libre = UUID.randomUUID();
        when(calibrationTemplateServicePort.typesForAssignment()).thenReturn(List.of(
                new EquipmentTypeForCalibration(libre, "Balanza analitica", null, 0),
                new EquipmentTypeForCalibration(tipo, "Bascula",
                        new EquipmentTypeForCalibration.CalibrationRef(id, "Báscula de piso"), 2)));

        mockMvc.perform(get(RAIZ + "/equipment-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(libre.toString()))
                .andExpect(jsonPath("$[0].nombre").value("Balanza analitica"))
                .andExpect(jsonPath("$[0].calibracion").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$[0].borradoresAbiertos").value(0))
                .andExpect(jsonPath("$[1].calibracion.id").value(id.toString()))
                .andExpect(jsonPath("$[1].calibracion.nombre").value("Báscula de piso"))
                .andExpect(jsonPath("$[1].borradoresAbiertos").value(2));
    }

    @Test
    @DisplayName("PATCH lleva al servicio el tipo de la ruta y la plantilla del cuerpo, nivel por nivel")
    void declarar() throws Exception {
        when(calibrationTemplateServicePort.declare(any())).thenReturn(detalle(plantilla()));

        mockMvc.perform(patch(ruta()).contentType(MediaType.APPLICATION_JSON).content(CUERPO.formatted(parametro, unidad)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parametros[0].nombre").value("Masa"));

        ArgumentCaptor<DeclareCalibrationTemplateCommand> comando =
                ArgumentCaptor.forClass(DeclareCalibrationTemplateCommand.class);
        verify(calibrationTemplateServicePort).declare(comando.capture());
        assertThat(comando.getValue().idPlantilla()).isEqualTo(id);
        assertThat(comando.getValue().nombre()).isEqualTo("Báscula de piso");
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
        CalibrationTemplate conLibre = CalibrationTemplate.rehydrate(id, "Termohigrómetro", CalibrationFamily.TERMOMETRIA,
                true, "Comparación directa", List.of(
                new CalibrationParameter(parametro, "Temperatura", unidad, 1, false, List.of(new CalibrationTest(
                        UUID.randomUUID(), CalibrationShape.EXACTITUD, 1, null, List.of(new CalibrationPoint(
                                UUID.randomUUID(), 1, null, null, new BigDecimal("1.000000"), false)))))), List.of());
        when(calibrationTemplateServicePort.declare(any())).thenReturn(detalle(conLibre));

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
                "{\"metodo\": \"M\", \"parametros\": [" + unParametro("n".repeat(81), 1) + "]}",
                "{\"nombre\": \"" + "n".repeat(121) + "\", \"metodo\": \"M\", \"parametros\": ["
                        + unParametro("Masa", 1) + "]}")) {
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
        when(calibrationTemplateServicePort.declare(any())).thenReturn(detalle(plantilla()));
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
                .thenThrow(new CalibrationParameterNotFoundException(id, parametro));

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

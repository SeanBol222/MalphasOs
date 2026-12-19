package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.equipment.application.services.equipmentType.commands.DeclareVerificationsCommand;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.VerificationPointRequest;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.client.domain.exception.ServiceAreaNotFoundException;
import com.malphasos.malphasos.equipment.application.ports.input.*;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RegisterClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RelocateManyClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.model.clientEquipment.RelocationOutcome;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.UpdateClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.model.commands.CreateModelCommand;
import com.malphasos.malphasos.equipment.domain.brand.Brand;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationMode;
import com.malphasos.malphasos.equipment.domain.equipmentType.TypeVerification;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationPoint;
import com.malphasos.malphasos.equipment.domain.magnitude.Magnitude;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.model.Model;
import com.malphasos.malphasos.equipment.domain.model.RiskClass;
import com.malphasos.malphasos.equipment.application.services.model.commands.DescribeModelCommand;
import com.malphasos.malphasos.equipment.domain.model.TechnicalSheet;
import com.malphasos.malphasos.equipment.domain.exception.CrossClientRelocationException;
import com.malphasos.malphasos.equipment.domain.exception.ModelNotFoundException;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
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
import tools.jackson.databind.json.JsonMapper;

/** Contrato HTTP del catálogo de equipos. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EquipmentRestAdapterTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JsonMapper jsonMapper;

    @MockitoBean private ManufacturerServicePort manufacturerServicePort;
    @MockitoBean private BrandServicePort brandServicePort;
    @MockitoBean private EquipmentTypeServicePort equipmentTypeServicePort;
    @MockitoBean private EquipmentServicePort equipmentServicePort;
    @MockitoBean private ModelServicePort modelServicePort;
    @MockitoBean private ClientEquipmentServicePort clientEquipmentServicePort;

    private static final UUID ID_TEMPERATURA = UUID.randomUUID();
    private static final UUID ID_GRADOS = UUID.randomUUID();
    private static final UUID ID_HUMEDAD = UUID.randomUUID();
    private static final UUID ID_PORCIENTO = UUID.randomUUID();

    private static final Magnitude TEMPERATURA =
            new Magnitude(ID_TEMPERATURA, "temperatura", "Temperatura", true);
    private static final MeasurementUnit GRADOS =
            new MeasurementUnit(ID_GRADOS, ID_TEMPERATURA, "°C", "grado Celsius", true);
    private static final Magnitude HUMEDAD =
            new Magnitude(ID_HUMEDAD, "humedad_relativa", "Humedad relativa", true);
    private static final MeasurementUnit PORCIENTO =
            new MeasurementUnit(ID_PORCIENTO, ID_HUMEDAD, "%HR", "por ciento de humedad relativa", true);

    /** Un tipo con la modalidad indicada en temperatura, o sin ninguna verificación si llega nula. */
    private EquipmentType unTipo(VerificationMode modalidad) {
        return tipoCon(modalidad == null
                ? List.of()
                : List.of(unaVerificacion(TEMPERATURA, GRADOS, modalidad)));
    }

    private EquipmentType tipoCon(List<TypeVerification> verificaciones) {
        return EquipmentType.rehydrate(UUID.randomUUID(), "Monitor", "Def", "Cuid", "Electronica",
                "Monitoreo", "Paño seco", verificaciones, true);
    }

    /** Las modalidades constantes traen un punto; la variable, ninguno. */
    private TypeVerification unaVerificacion(
            Magnitude magnitud, MeasurementUnit unidad, VerificationMode modalidad) {

        boolean constante = modalidad == VerificationMode.PATRON_CONSTANTE
                || modalidad == VerificationMode.EQUIPO_CONSTANTE;

        return TypeVerification.of(
                magnitud,
                unidad,
                modalidad,
                constante ? List.of(VerificationPoint.of(1, new BigDecimal("100"))) : List.of());
    }

    @Test
    @DisplayName("POST de una marca valida responde 201")
    void crearMarca() throws Exception {
        when(brandServicePort.create(any())).thenReturn(Brand.rehydrate(UUID.randomUUID(), "Philips", true));

        mockMvc.perform(post("/v1/api/brands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new NamedRequest("Philips"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombre").value("Philips"));
    }

    @Test
    @DisplayName("una marca sin nombre se rechaza sin llegar al servicio")
    void marcaSinNombre() throws Exception {
        mockMvc.perform(post("/v1/api/brands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new NamedRequest("  "))))
                .andExpect(status().isBadRequest());

        verify(brandServicePort, never()).create(any());
    }

    @Test
    @DisplayName("el tipo expone verificable derivado de que haya verificaciones")
    void verificableDerivado() throws Exception {
        when(equipmentTypeServicePort.findAll())
                .thenReturn(List.of(unTipo(VerificationMode.PATRON_CONSTANTE)));

        mockMvc.perform(get("/v1/api/equipment-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].verificable").value(true))
                .andExpect(jsonPath("$[0].verificaciones[0].modalidad").value("PATRON_CONSTANTE"))
                // El amperaje se miraba aqui hasta V15; ahora es del modelo, y el tipo expone su uso.
                .andExpect(jsonPath("$[0].amperaje").doesNotExist())
                .andExpect(jsonPath("$[0].uso").value("Monitoreo"));
    }

    @Test
    @DisplayName("sin verificaciones, el tipo se expone como no verificable")
    void noVerificable() throws Exception {
        when(equipmentTypeServicePort.findAll()).thenReturn(List.of(unTipo(null)));

        mockMvc.perform(get("/v1/api/equipment-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].verificable").value(false))
                .andExpect(jsonPath("$[0].verificaciones").isEmpty());
    }

    @Test
    @DisplayName("un tipo con dos magnitudes expone las dos, cada una con su unidad")
    void dosMagnitudes() throws Exception {
        // Es el caso que forzo el cambio del 2026-10-03: un termohigrometro no son dos tipos de equipo.
        when(equipmentTypeServicePort.findAll()).thenReturn(List.of(tipoCon(List.of(
                unaVerificacion(TEMPERATURA, GRADOS, VerificationMode.PATRON_CONSTANTE),
                unaVerificacion(HUMEDAD, PORCIENTO, VerificationMode.PATRON_EQUIPO_VARIABLE)))));

        mockMvc.perform(get("/v1/api/equipment-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].verificaciones.length()").value(2))
                .andExpect(jsonPath("$[0].verificaciones[0].magnitud").value("Temperatura"))
                .andExpect(jsonPath("$[0].verificaciones[0].unidad").value("°C"))
                // Sin cantidadDatos desde V74: en cada punto se toma una lectura.
                .andExpect(jsonPath("$[0].verificaciones[0].cantidadDatos").doesNotExist())
                .andExpect(jsonPath("$[0].verificaciones[0].puntos.length()").value(1))
                .andExpect(jsonPath("$[0].verificaciones[1].magnitud").value("Humedad relativa"))
                .andExpect(jsonPath("$[0].verificaciones[1].unidad").value("%HR"))
                // Con patron y equipo variables no hay puntos, y la respuesta lo refleja.
                .andExpect(jsonPath("$[0].verificaciones[1].cantidadDatos").doesNotExist())
                .andExpect(jsonPath("$[0].verificaciones[1].puntos").isEmpty());
    }

    @Test
    @DisplayName("la ruta de las verificaciones lleva magnitud, unidad y puntos, en su orden")
    void declararVerificaciones() throws Exception {
        // Los datos viajan juntos a proposito: por separado existiria el instante en que un tipo dice
        // verificar temperatura contra un patron constante sin decir contra que valor. Los puntos van en
        // el orden de la lista y un valor puede repetirse (V74).
        UUID id = UUID.randomUUID();
        ArgumentCaptor<DeclareVerificationsCommand> comando =
                ArgumentCaptor.forClass(DeclareVerificationsCommand.class);
        when(equipmentTypeServicePort.declareVerifications(any()))
                .thenReturn(unTipo(VerificationMode.PATRON_CONSTANTE));

        mockMvc.perform(patch("/v1/api/equipment-types/" + id + "/verifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new DeclareVerificationsRequest(
                                List.of(new TypeVerificationRequest(
                                        ID_TEMPERATURA,
                                        ID_GRADOS,
                                        VerificationMode.PATRON_CONSTANTE,
                                        List.of(new VerificationPointRequest(new BigDecimal("80")),
                                                new VerificationPointRequest(new BigDecimal("-20")),
                                                new VerificationPointRequest(new BigDecimal("80")))))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificaciones[0].cantidadDatos").doesNotExist());

        verify(equipmentTypeServicePort).declareVerifications(comando.capture());
        assertThat(comando.getValue().verificaciones()).hasSize(1);
        assertThat(comando.getValue().verificaciones().getFirst().puntos().stream()
                        .map(punto -> punto.valor().intValue()))
                .containsExactly(80, -20, 80);
        assertThat(comando.getValue().verificaciones().getFirst().magnitudId()).isEqualTo(ID_TEMPERATURA);
        assertThat(comando.getValue().verificaciones().getFirst().unidadId()).isEqualTo(ID_GRADOS);
    }

    @Test
    @DisplayName("la respuesta trae los puntos en el orden declarado, repetidos incluidos, cada uno con su id")
    void puntosEnOrdenEnLaRespuesta() throws Exception {
        when(equipmentTypeServicePort.findAll()).thenReturn(List.of(tipoCon(List.of(TypeVerification.of(
                TEMPERATURA, GRADOS, VerificationMode.PATRON_CONSTANTE,
                Stream.of("85", "95", "98", "98").map(v -> VerificationPoint.of(1, new BigDecimal(v))).toList())))));

        mockMvc.perform(get("/v1/api/equipment-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].verificaciones[0].puntos.length()").value(4))
                .andExpect(jsonPath("$[0].verificaciones[0].puntos[0].valor").value(85))
                .andExpect(jsonPath("$[0].verificaciones[0].puntos[1].valor").value(95))
                .andExpect(jsonPath("$[0].verificaciones[0].puntos[2].valor").value(98))
                .andExpect(jsonPath("$[0].verificaciones[0].puntos[3].valor").value(98))
                // La posicion no viaja: es la de la lista (D4).
                .andExpect(jsonPath("$[0].verificaciones[0].puntos[0].orden").doesNotExist());
    }

    @Test
    @DisplayName("la tolerancia viaja hasta el servicio y vuelve en la respuesta")
    void declararConTolerancia() throws Exception {
        ArgumentCaptor<DeclareVerificationsCommand> comando =
                ArgumentCaptor.forClass(DeclareVerificationsCommand.class);
        when(equipmentTypeServicePort.declareVerifications(any())).thenReturn(tipoCon(List.of(
                TypeVerification.of(TEMPERATURA, GRADOS, VerificationMode.PATRON_CONSTANTE,
                        List.of(VerificationPoint.of(1, new BigDecimal("100"))), new BigDecimal("0.5")))));

        mockMvc.perform(patch("/v1/api/equipment-types/" + UUID.randomUUID() + "/verifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new DeclareVerificationsRequest(
                                List.of(new TypeVerificationRequest(
                                        ID_TEMPERATURA,
                                        ID_GRADOS,
                                        VerificationMode.PATRON_CONSTANTE,
                                        List.of(new VerificationPointRequest(new BigDecimal("100"))),
                                        new BigDecimal("0.5")))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificaciones[0].tolerancia").value(0.5));

        verify(equipmentTypeServicePort).declareVerifications(comando.capture());
        assertThat(comando.getValue().verificaciones().getFirst().tolerancia())
                .isEqualByComparingTo("0.5");
    }

    @Test
    @DisplayName("una tolerancia cero o con cinco decimales se rechaza sin llegar al servicio")
    void toleranciaInvalida() {
        for (String tolerancia : new String[] {"0", "-1", "0.00001"}) {
            assertThatCode(() -> mockMvc.perform(patch("/v1/api/equipment-types/" + UUID.randomUUID()
                                    + "/verifications")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(new DeclareVerificationsRequest(
                                            List.of(new TypeVerificationRequest(
                                                    ID_TEMPERATURA,
                                                    ID_GRADOS,
                                                    VerificationMode.PATRON_CONSTANTE,
                                                    List.of(new VerificationPointRequest(
                                                            new BigDecimal("100"))),
                                                    new BigDecimal(tolerancia)))))))
                            .andExpect(status().isBadRequest()))
                    .describedAs("tolerancia " + tolerancia)
                    .doesNotThrowAnyException();
        }

        verify(equipmentTypeServicePort, never()).declareVerifications(any());
    }

    @Test
    @DisplayName("una verificacion sin magnitud no llega al servicio")
    void verificacionSinMagnitudSeRechaza() {
        // La validacion del cuerpo corre antes que el servicio, de modo que esto ni se intenta: es lo
        // que evita un 500 por una referencia ausente.
        assertThatCode(() -> mockMvc.perform(patch("/v1/api/equipment-types/" + UUID.randomUUID()
                                + "/verifications")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(jsonMapper.writeValueAsString(new DeclareVerificationsRequest(
                                        List.of(new TypeVerificationRequest(
                                                null,
                                                ID_GRADOS,
                                                VerificationMode.PATRON_CONSTANTE,
                                                List.of(new VerificationPointRequest(
                                                        new BigDecimal("100")))))))))
                        .andExpect(status().isBadRequest()))
                .doesNotThrowAnyException();

        verify(equipmentTypeServicePort, never()).declareVerifications(any());
    }

    /** Una verificación de temperatura con tantos puntos como se pidan, todos en 100. */
    private static TypeVerificationRequest conPuntos(int cuantos) {
        return new TypeVerificationRequest(ID_TEMPERATURA, ID_GRADOS, VerificationMode.PATRON_CONSTANTE,
                Stream.generate(() -> new VerificationPointRequest(new BigDecimal("100"))).limit(cuantos).toList());
    }

    @Test
    @DisplayName("101 puntos en una verificacion son un 400 que no llega al servicio, y 100 se admiten (2026-12-14)")
    void topeDePuntos() throws Exception {
        // Hallazgo de la revision de seguridad: sin tope, una peticion podia declarar millones de puntos, y cada
        // reporte nuevo los copiaria. Que no llegue al servicio es que no se escribe ninguna fila.
        mockMvc.perform(patch("/v1/api/equipment-types/" + UUID.randomUUID() + "/verifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new DeclareVerificationsRequest(List.of(conPuntos(101))))))
                .andExpect(status().isBadRequest());
        verify(equipmentTypeServicePort, never()).declareVerifications(any());

        when(equipmentTypeServicePort.declareVerifications(any())).thenReturn(unTipo(VerificationMode.PATRON_CONSTANTE));
        mockMvc.perform(patch("/v1/api/equipment-types/" + UUID.randomUUID() + "/verifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new DeclareVerificationsRequest(List.of(conPuntos(100))))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("21 verificaciones en un tipo son un 400 que no llega al servicio, al declararlas y al crearlo")
    void topeDeVerificaciones() throws Exception {
        List<TypeVerificationRequest> veintiuna = Stream.generate(() -> conPuntos(1)).limit(21).toList();

        mockMvc.perform(patch("/v1/api/equipment-types/" + UUID.randomUUID() + "/verifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new DeclareVerificationsRequest(veintiuna))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/v1/api/equipment-types")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new EquipmentTypeCreateRequest("Monitor", "Def", "Cuid",
                                "Electronica", null, null, veintiuna))))
                .andExpect(status().isBadRequest());

        verify(equipmentTypeServicePort, never()).declareVerifications(any());
        verify(equipmentTypeServicePort, never()).create(any());
    }

    @Test
    @DisplayName("una peticion antigua con cantidadDatos no falla: la propiedad se ignora (V74)")
    void cantidadDatosSeIgnora() throws Exception {
        // Hasta V74 se validaba entre 1 y 100 y un 0 era un 400. Ahora no existe, y un cliente que aun la
        // mande no se rompe: ni siquiera un valor que antes se rechazaba llega a importar.
        ArgumentCaptor<DeclareVerificationsCommand> comando =
                ArgumentCaptor.forClass(DeclareVerificationsCommand.class);
        when(equipmentTypeServicePort.declareVerifications(any()))
                .thenReturn(unTipo(VerificationMode.PATRON_CONSTANTE));

        mockMvc.perform(patch("/v1/api/equipment-types/" + UUID.randomUUID() + "/verifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"verificaciones": [{"magnitudId": "%s", "unidadId": "%s",
                                  "modalidad": "PATRON_CONSTANTE", "cantidadDatos": 0,
                                  "puntos": [{"valor": 100}]}]}
                                """.formatted(ID_TEMPERATURA, ID_GRADOS)))
                .andExpect(status().isOk());

        verify(equipmentTypeServicePort).declareVerifications(comando.capture());
        assertThat(comando.getValue().verificaciones().getFirst().puntos()).hasSize(1);
    }

    @Test
    @DisplayName("las verificaciones tienen ruta propia, y la lista vacia revierte el tipo")
    void quitarVerificaciones() throws Exception {
        UUID id = UUID.randomUUID();
        when(equipmentTypeServicePort.declareVerifications(any())).thenReturn(unTipo(null));

        mockMvc.perform(patch("/v1/api/equipment-types/" + id + "/verifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(
                                new DeclareVerificationsRequest(List.of()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificable").value(false));
    }

    @Test
    @DisplayName("la asociacion marca-tipo no ofrece operacion de cambio")
    void asociacionSinPatch() throws Exception {
        // Sus dos referencias son inmutables: si esta mal se retira y se crea la correcta.
        mockMvc.perform(patch("/v1/api/equipments/" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    @DisplayName("el alta de una unidad toma el area de la ruta, no del cuerpo")
    void areaDesdeLaRuta() throws Exception {
        UUID area = UUID.randomUUID();
        UUID modelo = UUID.randomUUID();
        when(clientEquipmentServicePort.register(any())).thenReturn(ClientEquipment.rehydrate(
                UUID.randomUUID(), "SN-001", modelo, area, null, null, null, null, null, true));

        mockMvc.perform(post("/v1/api/service-areas/" + area + "/equipments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new ClientEquipmentRegisterRequest(
                                "SN-001", modelo, "INV-42", LocalDate.now().minusYears(1), 5_000_000L, null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.idAreaServicio").value(area.toString()));

        ArgumentCaptor<RegisterClientEquipmentCommand> comando =
                ArgumentCaptor.forClass(RegisterClientEquipmentCommand.class);
        verify(clientEquipmentServicePort).register(comando.capture());

        assertThat(comando.getValue().idAreaServicio()).isEqualTo(area);
    }

    @Test
    @DisplayName("el alta sin serie llega al servicio, y la respuesta dice que la serie es provisional")
    void altaSinSerie() throws Exception {
        UUID area = UUID.randomUUID();
        UUID modelo = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        when(clientEquipmentServicePort.register(any())).thenReturn(ClientEquipment.rehydrate(
                id, "P:" + id.toString().substring(0, 6), modelo, area, null, null, null, null, null, true));

        mockMvc.perform(post("/v1/api/service-areas/" + area + "/equipments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idModelo\":\"" + modelo + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.serieProvisional").value(true));

        ArgumentCaptor<RegisterClientEquipmentCommand> comando =
                ArgumentCaptor.forClass(RegisterClientEquipmentCommand.class);
        verify(clientEquipmentServicePort).register(comando.capture());
        assertThat(comando.getValue().serie()).isNull();
    }

    @Test
    @DisplayName("una unidad con su serie no es provisional")
    void conSerieNoEsProvisional() throws Exception {
        UUID id = UUID.randomUUID();
        when(clientEquipmentServicePort.findById(any(), any())).thenReturn(ClientEquipment.rehydrate(
                id, "SN-001", UUID.randomUUID(), UUID.randomUUID(), null, null, null, null, null, true));

        mockMvc.perform(get("/v1/api/client-equipments/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serieProvisional").value(false));
    }

    @Test
    @DisplayName("editar lleva la serie real al servicio")
    void editarConSerie() throws Exception {
        UUID id = UUID.randomUUID();
        when(clientEquipmentServicePort.update(any())).thenReturn(ClientEquipment.rehydrate(
                id, "SN-REAL", UUID.randomUUID(), UUID.randomUUID(), null, null, null, null, null, true));

        mockMvc.perform(patch("/v1/api/client-equipments/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serie\":\"SN-REAL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serie").value("SN-REAL"));

        ArgumentCaptor<UpdateClientEquipmentCommand> comando =
                ArgumentCaptor.forClass(UpdateClientEquipmentCommand.class);
        verify(clientEquipmentServicePort).update(comando.capture());
        assertThat(comando.getValue().serie()).isEqualTo("SN-REAL");
        assertThat(comando.getValue().id()).isEqualTo(id);
    }

    @Test
    @DisplayName("una fecha de compra futura se rechaza sin llegar al servicio")
    void fechaFutura() throws Exception {
        mockMvc.perform(post("/v1/api/service-areas/" + UUID.randomUUID() + "/equipments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new ClientEquipmentRegisterRequest(
                                "SN-001", UUID.randomUUID(), null, LocalDate.now().plusDays(1), null, null))))
                .andExpect(status().isBadRequest());

        verify(clientEquipmentServicePort, never()).register(any());
    }

    @Test
    @DisplayName("un area de servicio inexistente responde 404, no un conflicto de datos")
    void areaInexistente() throws Exception {
        UUID area = UUID.randomUUID();
        when(clientEquipmentServicePort.register(any()))
                .thenThrow(new ServiceAreaNotFoundException(area));

        mockMvc.perform(post("/v1/api/service-areas/" + area + "/equipments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new ClientEquipmentRegisterRequest(
                                "SN-001", UUID.randomUUID(), null, null, null, null))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_009"));
    }

    @Test
    @DisplayName("el alta de un modelo exige su nombre, y no llega al servicio sin el")
    void modeloSinNombre() throws Exception {
        // La validacion del cuerpo corre antes que el servicio: es lo que evita un 500 por un nombre
        // en blanco, que la columna rechazaria.
        mockMvc.perform(post("/v1/api/models")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new ModelCreateRequest(
                                "  ", "INV-1", UUID.randomUUID(), UUID.randomUUID(), null))))
                .andExpect(status().isBadRequest());

        verify(modelServicePort, never()).create(any());
    }

    @Test
    @DisplayName("el alta manda el nombre al servicio, y la respuesta lo devuelve")
    void modeloConNombre() throws Exception {
        UUID fabricante = UUID.randomUUID();
        UUID equipo = UUID.randomUUID();
        ArgumentCaptor<CreateModelCommand> comando = ArgumentCaptor.forClass(CreateModelCommand.class);
        when(modelServicePort.create(any())).thenReturn(
                Model.rehydrate(UUID.randomUUID(), "IdeaPad 3", "INV-1", fabricante, equipo, TechnicalSheet.EMPTY, true));

        mockMvc.perform(post("/v1/api/models")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new ModelCreateRequest(
                                "IdeaPad 3", "INV-1", fabricante, equipo, null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombre").value("IdeaPad 3"));

        verify(modelServicePort).create(comando.capture());
        assertThat(comando.getValue().nombre()).isEqualTo("IdeaPad 3");
    }

    @Test
    @DisplayName("renombrar un modelo tiene su ruta, igual que renombrar una marca")
    void renombrarModelo() throws Exception {
        UUID id = UUID.randomUUID();
        when(modelServicePort.rename(any())).thenReturn(
                Model.rehydrate(id, "IdeaPad 5", null, UUID.randomUUID(), UUID.randomUUID(), TechnicalSheet.EMPTY, true));

        mockMvc.perform(patch("/v1/api/models/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new NamedRequest("IdeaPad 5"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("IdeaPad 5"));
    }

    @Test
    @DisplayName("la ficha tecnica tiene su ruta, y llega entera al servicio")
    void fichaTecnica() throws Exception {
        UUID id = UUID.randomUUID();
        ArgumentCaptor<DescribeModelCommand> comando = ArgumentCaptor.forClass(DescribeModelCommand.class);
        when(modelServicePort.describe(any())).thenReturn(Model.rehydrate(id, "GS14", null, UUID.randomUUID(),
                UUID.randomUUID(), new TechnicalSheet(RiskClass.I, null, "Baterias", null, null,
                        new BigDecimal("0.50"), null, "0 a 200 kg", "0,1 kg"), true));

        mockMvc.perform(patch("/v1/api/models/" + id + "/technical-sheet")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"riesgo\":\"I\",\"alimentacion\":\"Baterias\",\"amperaje\":0.5,"
                                + "\"rango\":\"0 a 200 kg\",\"resolucion\":\"0,1 kg\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fichaTecnica.riesgo").value("I"))
                .andExpect(jsonPath("$.fichaTecnica.alimentacion").value("Baterias"))
                .andExpect(jsonPath("$.fichaTecnica.rango").value("0 a 200 kg"))
                .andExpect(jsonPath("$.fichaTecnica.resolucion").value("0,1 kg"));

        verify(modelServicePort).describe(comando.capture());
        assertThat(comando.getValue().id()).isEqualTo(id);
        assertThat(comando.getValue().fichaTecnica().riesgo()).isEqualTo(RiskClass.I);
        assertThat(comando.getValue().fichaTecnica().voltaje()).isNull();
        assertThat(comando.getValue().fichaTecnica().rango()).isEqualTo("0 a 200 kg");
        assertThat(comando.getValue().fichaTecnica().resolucion()).isEqualTo("0,1 kg");
    }

    @Test
    @DisplayName("una ficha con un voltaje en cero o un amperaje con tres decimales no llega al servicio")
    void fichaInvalida() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(patch("/v1/api/models/" + id + "/technical-sheet")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"voltaje\":0}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/v1/api/models/" + id + "/technical-sheet")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amperaje\":1.255}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/v1/api/models/" + id + "/technical-sheet")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"riesgo\":\"IV\"}"))
                .andExpect(status().isBadRequest());

        verify(modelServicePort, never()).describe(any());
    }

    @Test
    @DisplayName("un modelo inexistente responde 404 con el codigo del catalogo")
    void modeloInexistente() throws Exception {
        UUID id = UUID.randomUUID();
        when(modelServicePort.findById(id)).thenThrow(new ModelNotFoundException(id));

        mockMvc.perform(get("/v1/api/models/" + id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_005"));
    }

    @Test
    @DisplayName("una regla del servicio se traduce a 400, no a 500")
    void reglaDelServicio() throws Exception {
        when(clientEquipmentServicePort.register(any()))
                .thenThrow(new IllegalArgumentException("No se puede incorporar una unidad de un modelo retirado"));

        mockMvc.perform(post("/v1/api/service-areas/" + UUID.randomUUID() + "/equipments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(new ClientEquipmentRegisterRequest(
                                "SN-001", UUID.randomUUID(), null, null, null, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_007"));
    }

    @Test
    @DisplayName("trasladar a un area de otro cliente responde 409 con el codigo propio")
    void trasladarAAreaDeOtroCliente() throws Exception {
        UUID id = UUID.randomUUID();
        UUID areaDestino = UUID.randomUUID();
        when(clientEquipmentServicePort.relocate(any())).thenThrow(new CrossClientRelocationException(
                id, areaDestino, UUID.randomUUID(), UUID.randomUUID()));

        mockMvc.perform(patch("/v1/api/client-equipments/" + id + "/service-area/" + areaDestino))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_010"))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.timestamp").exists());
    }

    // ------------------------------------------------------------------------
    // El traslado por lote (2026-12-18)
    // ------------------------------------------------------------------------

    private static String losEquipos(UUID... ids) {
        StringBuilder json = new StringBuilder("{\"idsEquipos\":[");
        for (int i = 0; i < ids.length; i++) {
            json.append(i == 0 ? "" : ",").append('"').append(ids[i]).append('"');
        }

        return json.append("]}").toString();
    }

    @Test
    @DisplayName("PATCH del traslado por lote responde 200 con los trasladados y cada rechazado con su codigo y su mensaje")
    void trasladarPorLote() throws Exception {
        UUID area = UUID.randomUUID();
        UUID pasa = UUID.randomUUID();
        UUID noExiste = UUID.randomUUID();
        UUID ajeno = UUID.randomUUID();
        UUID enOrden = UUID.randomUUID();
        when(clientEquipmentServicePort.relocateMany(any())).thenReturn(new RelocationOutcome(List.of(pasa), List.of(
                new RelocationOutcome.Rejection(noExiste, RelocationOutcome.Reason.NOT_FOUND),
                new RelocationOutcome.Rejection(ajeno, RelocationOutcome.Reason.CROSS_CLIENT),
                new RelocationOutcome.Rejection(enOrden, RelocationOutcome.Reason.IN_UNEXECUTED_WORK_ORDER))));

        mockMvc.perform(patch("/v1/api/client-equipments/service-area/" + area)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(losEquipos(pasa, noExiste, ajeno, enOrden)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trasladados.length()").value(1))
                .andExpect(jsonPath("$.trasladados[0]").value(pasa.toString()))
                .andExpect(jsonPath("$.rechazados.length()").value(3))
                .andExpect(jsonPath("$.rechazados[0].idEquipo").value(noExiste.toString()))
                .andExpect(jsonPath("$.rechazados[0].codigo").value("ERR_EQUIPMENT_006"))
                .andExpect(jsonPath("$.rechazados[0].mensaje").value("Client equipment not found"))
                .andExpect(jsonPath("$.rechazados[1].idEquipo").value(ajeno.toString()))
                .andExpect(jsonPath("$.rechazados[1].codigo").value("ERR_EQUIPMENT_010"))
                .andExpect(jsonPath("$.rechazados[1].mensaje").value("Relocation across clients is not allowed"))
                .andExpect(jsonPath("$.rechazados[2].idEquipo").value(enOrden.toString()))
                .andExpect(jsonPath("$.rechazados[2].codigo").value("ERR_EQUIPMENT_021"))
                .andExpect(jsonPath("$.rechazados[2].mensaje")
                        .value("The unit is in a work order that has not been executed"));

        verify(clientEquipmentServicePort).relocateMany(
                new RelocateManyClientEquipmentCommand(List.of(pasa, noExiste, ajeno, enOrden), area));
    }

    @Test
    @DisplayName("el traslado por lote responde 200 aunque se rechacen todos")
    void trasladarPorLoteTodosRechazados() throws Exception {
        UUID enOrden = UUID.randomUUID();
        when(clientEquipmentServicePort.relocateMany(any())).thenReturn(new RelocationOutcome(List.of(), List.of(
                new RelocationOutcome.Rejection(enOrden, RelocationOutcome.Reason.IN_UNEXECUTED_WORK_ORDER))));

        mockMvc.perform(patch("/v1/api/client-equipments/service-area/" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(losEquipos(enOrden)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trasladados.length()").value(0))
                .andExpect(jsonPath("$.rechazados[0].codigo").value("ERR_EQUIPMENT_021"));
    }

    @Test
    @DisplayName("el traslado por lote a un area inexistente responde 404 con ERR_EQUIPMENT_009")
    void trasladarPorLoteAreaInexistente() throws Exception {
        UUID area = UUID.randomUUID();
        when(clientEquipmentServicePort.relocateMany(any())).thenThrow(new ServiceAreaNotFoundException(area));

        mockMvc.perform(patch("/v1/api/client-equipments/service-area/" + area)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(losEquipos(UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_009"));
    }

    @Test
    @DisplayName("el traslado por lote a un area cerrada, o con una lista invalida, responde 400 con ERR_EQUIPMENT_007")
    void trasladarPorLoteInvalido() throws Exception {
        when(clientEquipmentServicePort.relocateMany(any()))
                .thenThrow(new IllegalArgumentException("Un equipo aparece dos veces en el traslado"));

        mockMvc.perform(patch("/v1/api/client-equipments/service-area/" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(losEquipos()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_007"));
    }

    @Test
    @DisplayName("el traslado por lote sin la lista responde 400 y no llega al servicio")
    void trasladarPorLoteSinLista() throws Exception {
        mockMvc.perform(patch("/v1/api/client-equipments/service-area/" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verify(clientEquipmentServicePort, never()).relocateMany(any());
    }

    @Test
    @DisplayName("los siete recursos aparecen en el grupo de OpenAPI del modulo")
    void recursosDocumentados() throws Exception {
        // Un patron de grupo que no case con ninguna ruta real no falla: deja el recurso fuera de
        // Swagger en silencio. Tres de estos siete se habian quedado fuera por esa via, y el
        // septimo -- el catalogo metrologico, del 2026-10-03 -- se quedo fuera tambien al nacer:
        // se escribio el controlador y nadie anadio su patron al grupo. Esta prueba lo delato.
        String docs = mockMvc.perform(get("/v3/api-docs/equipment"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(docs)
                .describedAs("Todo recurso del catalogo debe estar en su grupo de OpenAPI")
                .contains("/v1/api/manufacturers")
                .contains("/v1/api/brands")
                .contains("/v1/api/equipment-types")
                .contains("/v1/api/equipments")
                .contains("/v1/api/models")
                .contains("/v1/api/client-equipments")
                .contains("/v1/api/magnitudes")
                // Los protocolos, del 2026-10-10. Al nacer, ninguna prueba se entero de sus dos
                // controladores: esta lista no los nombraba.
                .contains("/v1/api/protocols")
                .contains("/v1/api/equipment-types/{id}/protocols")
                // El listado del rediseño, del 2026-10-11: cabe en el patron de las unidades, y
                // por eso mismo hay que nombrarlo, para que deje de caber sin que nadie se entere.
                .contains("/v1/api/client-equipments/overview")
                .contains("/v1/api/client-equipments/summary")
                .contains("/v1/api/protocols/by-type")
                .contains("/v1/api/reference-standards")
                // La plantilla de calibración de un tipo, de V70: cuelga de /equipment-types/**, que ya estaba,
                // y por eso mismo hay que nombrarla.
                .contains("/v1/api/equipment-types/{id}/calibration-template")
                // La incertidumbre del certificado de un patrón, de V70.
                .contains("/v1/api/reference-standards/{id}/uncertainties")
                // Los patrones de cada parámetro de calibración, de V70.
                .contains("/v1/api/equipment-types/{id}/calibration-template/reference-standards")
                // Las calibraciones compartidas, de V75: un recurso propio, con su patrón en el grupo.
                .contains("/v1/api/calibration-templates")
                .contains("/v1/api/calibration-templates/equipment-types")
                .contains("/v1/api/calibration-templates/{id}")
                .contains("/v1/api/calibration-templates/{id}/copies")
                .contains("/v1/api/calibration-templates/{id}/equipment-types")
                .contains("/v1/api/calibration-templates/{id}/reference-standards")
                .contains("/v1/api/calibration-templates/{id}/parameters/{idParametro}/reference-standards")
                // El certificado en PDF de un patron y su lectura con IA, de V77: cuelgan de /reference-standards/**.
                .contains("/v1/api/reference-standards/certificate-reading")
                .contains("/v1/api/reference-standards/{id}/certificate-readings")
                .contains("/v1/api/reference-standards/{id}/certificates")
                .contains("/v1/api/reference-standards/{id}/certificates/{huella}")
                // El traslado por lote, del 2026-12-18: cabe en el patron de las unidades, y por eso se nombra.
                .contains("/v1/api/client-equipments/service-area/{idAreaServicio}")
                // Las dos escrituras por tipo salieron con V75: que no vuelvan sin que nadie se entere.
                .doesNotContain("/v1/api/equipment-types/{id}/calibration-parameters/{idParametro}/reference-standards");
    }

    @Test
    @DisplayName("el contrato dice qué campos de una calibración pueden ser nulos, como lo lee el generador del frontend")
    void nulosDeLaCalibracion() throws Exception {
        // En OpenAPI 3.1 lo nulo es un tipo más. La «sin declarar» llega con id, nombre, familia y método nulos, y un
        // tipo sin calibración con calibracion nula: si el contrato no lo dice, el frontend los trata como presentes.
        var esquemas = jsonMapper.readTree(mockMvc.perform(get("/v3/api-docs/equipment"))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get("components").get("schemas");

        var calibracion = esquemas.get("CalibrationTemplateResponse").get("properties");
        for (String campo : List.of("id", "nombre", "familia", "metodo")) {
            assertThat(calibracion.get(campo).get("type").toString()).describedAs(campo).contains("\"null\"");
        }
        assertThat(calibracion.get("activa").get("type").asString()).isEqualTo("boolean");

        var deUnTipo = esquemas.get("EquipmentTypeForCalibrationResponse").get("properties").get("calibracion");
        assertThat(deUnTipo.has("$ref")).isFalse();
        assertThat(deUnTipo.get("oneOf").toString())
                .contains("#/components/schemas/EquipmentTypeCalibrationRefResponse")
                .contains("{\"type\":\"null\"}");
    }

    @Test
    @DisplayName("el contrato dice qué campos del certificado de un patrón pueden ser nulos (V77)")
    void nulosDelCertificado() throws Exception {
        var esquemas = jsonMapper.readTree(mockMvc.perform(get("/v3/api-docs/equipment"))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get("components").get("schemas");

        assertThat(esquemas.get("ReferenceStandardResponse").get("properties").get("certificadoPdf").toString())
                .contains("\"null\"");
        assertThat(esquemas.get("StandardCertificatePdfResponse").get("properties").get("subidoPor").toString())
                .contains("\"null\"");
        var anterior = esquemas.get("PreviousCertificateResponse").get("properties");
        for (String campo : List.of("empresaCalibradora", "fechaCalibracion", "pdf")) {
            assertThat(anterior.get(campo).toString()).describedAs(campo).contains("\"null\"");
        }
        var lectura = esquemas.get("CertificateReadingResponse").get("properties");
        assertThat(lectura.get("motivo").toString()).contains("\"null\"");
        assertThat(lectura.get("propuesta").toString()).contains("\"null\"");
        var incertidumbre = esquemas.get("CertificateReadingUncertainty").get("properties");
        for (String campo : List.of("idUnidad", "incertidumbre", "factorCobertura", "pagina", "punto", "nota")) {
            assertThat(incertidumbre.get(campo).toString()).describedAs(campo).contains("\"null\"");
        }
        assertThat(incertidumbre.get("puntosLeidos").toString()).doesNotContain("\"null\"");
        assertThat(esquemas.get("CertificateReadingText").get("properties").get("valor").toString())
                .contains("\"null\"");
    }

    @Test
    @DisplayName("DELETE de una unidad responde 204 y la da de baja sin borrarla")
    void darDeBaja() throws Exception {
        mockMvc.perform(delete("/v1/api/client-equipments/" + UUID.randomUUID()))
                .andExpect(status().isNoContent());

        verify(clientEquipmentServicePort).decommission(any());
    }
}

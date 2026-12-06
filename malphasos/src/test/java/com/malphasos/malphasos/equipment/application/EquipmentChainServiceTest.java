package com.malphasos.malphasos.equipment.application;

import static org.mockito.Mockito.lenient;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentSerialTakenException;
import com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentInUseException;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.CorrectClientEquipmentCommand;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.client.application.ports.input.ServiceAreaServicePort;
import com.malphasos.malphasos.client.application.ports.input.ClientOwnershipPort;
import com.malphasos.malphasos.client.domain.exception.ServiceAreaNotFoundException;
import com.malphasos.malphasos.client.domain.serviceArea.ServiceArea;
import com.malphasos.malphasos.equipment.application.ports.input.BrandServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentTypeServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ManufacturerServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ModelServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.ClientEquipmentPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.ModelPersistencePort;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.ClientEquipmentService;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RegisterClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RelocateClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.UpdateClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.equipment.EquipmentService;
import com.malphasos.malphasos.equipment.application.services.equipment.commands.CreateEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.model.ModelService;
import com.malphasos.malphasos.equipment.application.services.model.commands.CreateModelCommand;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.equipment.domain.equipment.Equipment;
import com.malphasos.malphasos.equipment.domain.exception.BrandNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CrossClientRelocationException;
import com.malphasos.malphasos.equipment.domain.model.Model;
import com.malphasos.malphasos.equipment.domain.model.TechnicalSheet;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.Payload;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * La cadena equipo → modelo → unidad. Lo que más importa aquí son las reglas que ninguna clave
 * foránea puede imponer, porque comprueban que algo esté <b>activo</b> y no solo que exista.
 */
@ExtendWith(MockitoExtension.class)
class EquipmentChainServiceTest {

    private static final UUID TIPO = UUID.randomUUID();
    private static final UUID MARCA = UUID.randomUUID();
    private static final UUID FABRICANTE = UUID.randomUUID();
    private static final UUID EQUIPO = UUID.randomUUID();
    private static final UUID MODELO = UUID.randomUUID();
    private static final UUID AREA = UUID.randomUUID();

    @Mock private EquipmentPersistencePort equipmentPort;
    @Mock private ModelPersistencePort modelPort;
    @Mock private ClientEquipmentPersistencePort unitPort;
    @Mock private EquipmentTypeServicePort typeService;
    @Mock private BrandServicePort brandService;
    @Mock private ManufacturerServicePort manufacturerService;
    @Mock private EquipmentServicePort equipmentService;
    @Mock private ModelServicePort modelService;
    @Mock private ServiceAreaServicePort areaService;
    @Mock private ClientOwnershipPort ownershipPort;
    @Mock private EventDispatcherPort dispatcher;
    @Mock private com.malphasos.malphasos.equipment.application.ports.output.WorkOrderAttendancePort workOrderAttendance;
    @Mock private com.malphasos.malphasos.equipment.application.ports.output.ClientEquipmentReportsPort reportsPort;
    @Mock private com.malphasos.malphasos.equipment.application.ports.output.ExternalInterventionPersistencePort externasPort;
    @Mock private com.malphasos.malphasos.equipment.application.ports.output.EquipmentPhotoPersistencePort fotoPort;

    @SuppressWarnings("unchecked")
    private List<DomainEvent<? extends Payload>> despachados() {
        ArgumentCaptor<List<? extends DomainEvent<? extends Payload>>> captor =
                ArgumentCaptor.forClass(List.class);
        verify(dispatcher).dispatchAll(captor.capture());

        return (List<DomainEvent<? extends Payload>>) captor.getValue();
    }

    @Nested
    @DisplayName("Asociacion marca-tipo")
    class Asociacion {

        private EquipmentService service() {
            return new EquipmentService(equipmentPort, typeService, brandService, dispatcher);
        }

        @Test
        @DisplayName("asociar comprueba que el tipo y la marca existan")
        void asociar() {
            when(equipmentPort.save(any(Equipment.class))).thenAnswer(i -> i.getArgument(0));

            service().create(new CreateEquipmentCommand(TIPO, MARCA));

            verify(typeService).findById(TIPO);
            verify(brandService).findById(MARCA);
            assertThat(despachados())
                    .extracting(evento -> evento.metadata().eventType())
                    .containsExactly("equipment.created");
        }

        @Test
        @DisplayName("si la marca no existe no se asocia nada")
        void marcaInexistente() {
            when(brandService.findById(MARCA)).thenThrow(new BrandNotFoundException(MARCA));

            assertThatThrownBy(() -> service().create(new CreateEquipmentCommand(TIPO, MARCA)))
                    .isInstanceOf(BrandNotFoundException.class);

            verify(equipmentPort, never()).save(any());
            verifyNoInteractions(dispatcher);
        }
    }

    @Nested
    @DisplayName("Modelo")
    class Modelo {

        private ModelService service() {
            return new ModelService(modelPort, manufacturerService, equipmentService, dispatcher);
        }

        @Test
        @DisplayName("no se registra un modelo sobre una asociacion retirada")
        void asociacionRetirada() {
            when(equipmentService.findById(EQUIPO))
                    .thenReturn(Equipment.rehydrate(EQUIPO, TIPO, MARCA, false));

            // La clave foranea comprueba que la fila exista, no que este activa.
            assertThatThrownBy(() ->
                            service().create(new CreateModelCommand("IdeaPad 3", "INV-1", FABRICANTE, EQUIPO)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("asociacion retirada");

            verify(modelPort, never()).save(any());
        }

        @Test
        @DisplayName("sobre una asociacion activa si se registra")
        void asociacionActiva() {
            when(equipmentService.findById(EQUIPO))
                    .thenReturn(Equipment.rehydrate(EQUIPO, TIPO, MARCA, true));
            when(modelPort.save(any(Model.class))).thenAnswer(i -> i.getArgument(0));

            service().create(new CreateModelCommand("IdeaPad 3", "INV-1", FABRICANTE, EQUIPO));

            verify(manufacturerService).findById(FABRICANTE);
            assertThat(despachados())
                    .extracting(evento -> evento.metadata().eventType())
                    .containsExactly("model.created");
        }
    }

    @Nested
    @DisplayName("Unidad de un cliente")
    class Unidad {

        private ClientEquipmentService service() {
            return new ClientEquipmentService(unitPort, modelService, areaService, ownershipPort, dispatcher, workOrderAttendance,
                    reportsPort, externasPort, fotoPort);
        }

        private void elAreaEsta(boolean activa) {
            when(areaService.findById(AREA, ReadScope.unrestricted()))
                    .thenReturn(ServiceArea.rehydrate(AREA, "UCI", UUID.randomUUID(), activa));
        }

        private void sonDelMismoCliente(UUID areaActual, UUID areaDestino, UUID cliente) {
            when(areaService.findOwningClient(areaActual)).thenReturn(cliente);
            when(areaService.findOwningClient(areaDestino)).thenReturn(cliente);
        }

        private void elModeloEsta(boolean activo) {
            when(modelService.findById(MODELO))
                    .thenReturn(Model.rehydrate(MODELO, "IdeaPad 3", "INV-1", FABRICANTE, EQUIPO, TechnicalSheet.EMPTY, activo));
        }

        @Test
        @DisplayName("incorporar una unidad consulta al modulo de clientes por el area")
        void incorporar() {
            elModeloEsta(true);
            elAreaEsta(true);
            when(unitPort.save(any(ClientEquipment.class))).thenAnswer(i -> i.getArgument(0));

            service().register(new RegisterClientEquipmentCommand(
                    "SN-001", MODELO, AREA, "INV-42", null, null));

            // Es la primera vez que equipment consulta a client.
            verify(areaService).findById(AREA, ReadScope.unrestricted());
            // En el alta no hay cliente previo que violar: es el area elegida la que define de
            // que cliente pasa a ser la unidad. Si alguien anadiera aqui una comprobacion de
            // cliente, no estaria defendiendo nada.
            verify(areaService, never()).findOwningClient(any());
            assertThat(despachados())
                    .extracting(evento -> evento.metadata().eventType())
                    .containsExactly("client-equipment.registered");
        }

        @Test
        @DisplayName("incorporar sin serie guarda la unidad con la provisional")
        void incorporarSinSerie() {
            elModeloEsta(true);
            elAreaEsta(true);
            when(unitPort.save(any(ClientEquipment.class))).thenAnswer(i -> i.getArgument(0));

            ClientEquipment guardada = service().register(new RegisterClientEquipmentCommand(
                    null, MODELO, AREA, null, null, null));

            assertThat(guardada.getSerie()).startsWith("P:");
        }

        @Test
        @DisplayName("editar pasa la serie real a la unidad, que reemplaza su provisional")
        void editarPoneLaSerieReal() {
            UUID id = UUID.randomUUID();
            when(unitPort.findById(id)).thenReturn(Optional.of(ClientEquipment.rehydrate(
                    id, "P:" + id.toString().substring(0, 6), MODELO, AREA, null, null, null, null,
                    "HV-CDN-0001", true)));
            when(unitPort.save(any(ClientEquipment.class))).thenAnswer(i -> i.getArgument(0));

            ClientEquipment editada = service().update(new UpdateClientEquipmentCommand(
                    id, null, null, null, null, "SN-REAL"));

            assertThat(editada.getSerie()).isEqualTo("SN-REAL");
            verify(unitPort).save(editada);
        }

        /** Una unidad con serie real, y lo que la cita (2026-12-05). */
        private UUID unidadCitadaPor(long reportes, long externas, boolean foto) {
            UUID id = UUID.randomUUID();
            when(unitPort.findById(id)).thenReturn(Optional.of(ClientEquipment.rehydrate(
                    id, "MAL-1", MODELO, AREA, null, null, null, null, "HV-CDN-0001", true)));
            when(reportsPort.reportsOf(id)).thenReturn(reportes);
            when(externasPort.countByEquipment(id)).thenReturn(externas);
            when(fotoPort.exists(id)).thenReturn(foto);
            return id;
        }

        @Test
        @DisplayName("corregir una unidad que nada cita le pone el modelo y la serie, y lo publica")
        void corregir() {
            UUID id = unidadCitadaPor(0, 0, false);
            elModeloEsta(true);
            when(unitPort.save(any(ClientEquipment.class))).thenAnswer(i -> i.getArgument(0));

            ClientEquipment corregida = service().correct(new CorrectClientEquipmentCommand(id, MODELO, "SN-BIEN"));

            assertThat(corregida.getSerie()).isEqualTo("SN-BIEN");
            verify(unitPort).serialTaken(MODELO, "SN-BIEN", id);
            assertThat(despachados()).hasSize(1);
        }

        @ParameterizedTest(name = "reportes={0}, externas={1}, foto={2}")
        @CsvSource({"1, 0, false", "0, 1, false", "0, 0, true"})
        @DisplayName("un reporte, una intervención externa o la foto la bloquean, y no se guarda nada")
        void citadaNoSeCorrige(long reportes, long externas, boolean foto) {
            UUID id = unidadCitadaPor(reportes, externas, foto);
            // Lo que rechazaría si la guarda no estuviera, estubado: el modelo vale y la serie está libre.
            lenient().when(modelService.findById(MODELO)).thenReturn(
                    Model.rehydrate(MODELO, "IdeaPad 3", "INV-1", FABRICANTE, EQUIPO, TechnicalSheet.EMPTY, true));

            assertThatThrownBy(() -> service().correct(new CorrectClientEquipmentCommand(id, MODELO, "SN-BIEN")))
                    .isInstanceOf(ClientEquipmentInUseException.class);
            verify(unitPort, never()).save(any());
        }

        @Test
        @DisplayName("la serie que ya tiene otra unidad del modelo se dice con su código, sin guardar")
        void serieTomada() {
            UUID id = unidadCitadaPor(0, 0, false);
            elModeloEsta(true);
            when(unitPort.serialTaken(MODELO, "SN-OTRA", id)).thenReturn(true);

            assertThatThrownBy(() -> service().correct(new CorrectClientEquipmentCommand(id, MODELO, "SN-OTRA")))
                    .isInstanceOf(ClientEquipmentSerialTakenException.class);
            verify(unitPort, never()).save(any());
        }

        @Test
        @DisplayName("no se le pone un modelo retirado, pero sí se le corrige la serie a uno que ya lo tiene")
        void modeloRetiradoAlCorregir() {
            UUID otro = UUID.randomUUID();
            UUID id = unidadCitadaPor(0, 0, false);
            when(modelService.findById(otro)).thenReturn(
                    Model.rehydrate(otro, "Viejo", null, FABRICANTE, EQUIPO, TechnicalSheet.EMPTY, false));

            assertThatThrownBy(() -> service().correct(new CorrectClientEquipmentCommand(id, otro, "SN-1")))
                    .isInstanceOf(IllegalArgumentException.class);

            elModeloEsta(false);
            when(unitPort.save(any(ClientEquipment.class))).thenAnswer(i -> i.getArgument(0));
            assertThat(service().correct(new CorrectClientEquipmentCommand(id, MODELO, "SN-1")).getSerie())
                    .isEqualTo("SN-1");
        }

        @Test
        @DisplayName("no se incorpora una unidad de un modelo retirado")
        void modeloRetirado() {
            elModeloEsta(false);

            assertThatThrownBy(() -> service().register(new RegisterClientEquipmentCommand(
                            "SN-001", MODELO, AREA, null, null, null)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("modelo retirado");

            verify(unitPort, never()).save(any());
        }

        @Test
        @DisplayName("no se instala un equipo en un area de servicio cerrada")
        void areaCerrada() {
            elModeloEsta(true);
            elAreaEsta(false);

            assertThatThrownBy(() -> service().register(new RegisterClientEquipmentCommand(
                            "SN-001", MODELO, AREA, null, null, null)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("area de servicio cerrada");

            verify(unitPort, never()).save(any());
        }

        @Test
        @DisplayName("tampoco se traslada a un area cerrada")
        void trasladarAAreaCerrada() {
            elAreaEsta(false);

            assertThatThrownBy(() ->
                            service().relocate(new RelocateClientEquipmentCommand(UUID.randomUUID(), AREA)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("cerrada");

            verify(unitPort, never()).save(any());
            // El area cerrada se rechaza antes de que exista una unidad que buscar, y antes de
            // preguntar de quien es cada area.
            verify(unitPort, never()).findById(any());
            verify(areaService, never()).findOwningClient(any());
        }

        /**
         * Este era el doble que Mockito dejaba pasar sin queja: {@code findOwningClient} nunca se
         * estubaba, devolvia {@code null} en las dos consultas, y {@code Objects.equals(null,
         * null)} es cierto. La guarda de cliente nunca se ejercia y la bateria en verde no decia
         * nada al respecto.
         */
        @Test
        @DisplayName("trasladar a un area activa del mismo cliente publica el hecho")
        void trasladar() {
            UUID id = UUID.randomUUID();
            UUID areaActual = UUID.randomUUID();
            UUID cliente = UUID.randomUUID();
            elAreaEsta(true);
            sonDelMismoCliente(areaActual, AREA, cliente);
            when(unitPort.findById(id)).thenReturn(Optional.of(ClientEquipment.rehydrate(
                    id, "SN-001", MODELO, areaActual, null, null, null, null, null, true)));
            when(unitPort.save(any(ClientEquipment.class))).thenAnswer(i -> i.getArgument(0));

            service().relocate(new RelocateClientEquipmentCommand(id, AREA));

            assertThat(despachados())
                    .extracting(evento -> evento.metadata().eventType())
                    .containsExactly("client-equipment.relocated");
        }

        @Test
        @DisplayName("una unidad en una orden sin ejecutar no se traslada, y no se guarda nada (V50)")
        void enUnaOrdenSinEjecutarNoSeTraslada() {
            UUID id = UUID.randomUUID();
            UUID areaActual = UUID.randomUUID();
            elAreaEsta(true);
            sonDelMismoCliente(areaActual, AREA, UUID.randomUUID());
            when(unitPort.findById(id)).thenReturn(Optional.of(ClientEquipment.rehydrate(
                    id, "SN-001", MODELO, areaActual, null, null, null, null, null, true)));
            when(workOrderAttendance.inUnexecutedWorkOrder(id)).thenReturn(true);

            assertThatThrownBy(() -> service().relocate(new RelocateClientEquipmentCommand(id, AREA)))
                    .isInstanceOf(com.malphasos.malphasos.equipment.domain.exception.RelocationDuringWorkOrderException.class)
                    .hasMessageContaining("orden de trabajo sin ejecutar");

            verify(unitPort, never()).save(any());
            verify(dispatcher, never()).dispatchAll(any());
        }

        @Test
        @DisplayName("«trasladarla» al area donde ya esta no es trasladarla, aunque este en una orden")
        void aLaMismaAreaNoLaFrena() {
            UUID id = UUID.randomUUID();
            elAreaEsta(true);
            sonDelMismoCliente(AREA, AREA, UUID.randomUUID());
            when(unitPort.findById(id)).thenReturn(Optional.of(ClientEquipment.rehydrate(
                    id, "SN-001", MODELO, AREA, null, null, null, null, null, true)));
            when(unitPort.save(any(ClientEquipment.class))).thenAnswer(i -> i.getArgument(0));
            // Estubado para que, si la guarda no mirara el area, fuera esto lo que la frenara.
            org.mockito.Mockito.lenient().when(workOrderAttendance.inUnexecutedWorkOrder(id)).thenReturn(true);

            assertThatCode(() -> service().relocate(new RelocateClientEquipmentCommand(id, AREA)))
                    .doesNotThrowAnyException();
        }

        /**
         * El caso que una implementacion perezosa rompe sin que nada mas falle: comparar sedes en
         * vez de clientes dejaria pasar exactamente este traslado, porque las dos areas son de
         * sedes distintas.
         */
        @Test
        @DisplayName("trasladar a un area de otra sede del mismo cliente tambien se permite")
        void trasladarEntreSedesDelMismoCliente() {
            UUID id = UUID.randomUUID();
            UUID areaActual = UUID.randomUUID();
            UUID cliente = UUID.randomUUID();
            elAreaEsta(true);
            // Las dos areas responden el mismo cliente aunque no se diga nada de sus sedes: son
            // sedes distintas por construccion, al ser UUID generados sin relacion entre si.
            sonDelMismoCliente(areaActual, AREA, cliente);
            when(unitPort.findById(id)).thenReturn(Optional.of(ClientEquipment.rehydrate(
                    id, "SN-001", MODELO, areaActual, null, null, null, null, null, true)));
            when(unitPort.save(any(ClientEquipment.class))).thenAnswer(i -> i.getArgument(0));

            ClientEquipment resultado = service().relocate(new RelocateClientEquipmentCommand(id, AREA));

            assertThat(resultado.getIdAreaServicio()).isEqualTo(AREA);
            assertThat(despachados())
                    .extracting(evento -> evento.metadata().eventType())
                    .containsExactly("client-equipment.relocated");
        }

        @Test
        @DisplayName("trasladar al area que ya se ocupa no publica nada, aunque si consulta y guarda")
        void trasladarALaMismaAreaEsIdempotente() {
            UUID id = UUID.randomUUID();
            UUID cliente = UUID.randomUUID();
            elAreaEsta(true);
            sonDelMismoCliente(AREA, AREA, cliente);
            when(unitPort.findById(id)).thenReturn(Optional.of(ClientEquipment.rehydrate(
                    id, "SN-001", MODELO, AREA, null, null, null, null, null, true)));
            when(unitPort.save(any(ClientEquipment.class))).thenAnswer(i -> i.getArgument(0));

            service().relocate(new RelocateClientEquipmentCommand(id, AREA));

            // Ineficiente, no incorrecto: hoy igual consulta la propiedad de las dos areas (la
            // misma, dos veces) y guarda, aunque nada cambie.
            verify(unitPort).save(any(ClientEquipment.class));
            assertThat(despachados()).isEmpty();
        }

        @Test
        @DisplayName("trasladar a un area de otro cliente se rechaza, sin guardar ni publicar")
        void trasladarAAreaDeOtroCliente() {
            UUID id = UUID.randomUUID();
            UUID areaActual = UUID.randomUUID();
            elAreaEsta(true);
            when(areaService.findOwningClient(AREA)).thenReturn(UUID.randomUUID());
            when(areaService.findOwningClient(areaActual)).thenReturn(UUID.randomUUID());
            when(unitPort.findById(id)).thenReturn(Optional.of(ClientEquipment.rehydrate(
                    id, "SN-001", MODELO, areaActual, null, null, null, null, null, true)));

            assertThatThrownBy(() -> service().relocate(new RelocateClientEquipmentCommand(id, AREA)))
                    .isInstanceOf(CrossClientRelocationException.class);

            verify(unitPort, never()).save(any());
            verifyNoInteractions(dispatcher);
        }

        @Test
        @DisplayName("un area de destino inexistente falla antes de mirar la unidad o el cliente")
        void trasladarAAreaInexistente() {
            UUID areaInexistente = UUID.randomUUID();
            when(areaService.findById(areaInexistente, ReadScope.unrestricted()))
                    .thenThrow(new ServiceAreaNotFoundException(areaInexistente));

            assertThatThrownBy(() -> service().relocate(
                            new RelocateClientEquipmentCommand(UUID.randomUUID(), areaInexistente)))
                    .isInstanceOf(ServiceAreaNotFoundException.class);

            verify(unitPort, never()).findById(any());
            verify(areaService, never()).findOwningClient(any());
        }

        @Test
        @DisplayName("una unidad inexistente con area activa responde con su propio 404")
        void trasladarUnidadInexistente() {
            UUID id = UUID.randomUUID();
            elAreaEsta(true);
            when(unitPort.findById(id)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service().relocate(new RelocateClientEquipmentCommand(id, AREA)))
                    .isInstanceOf(ClientEquipmentNotFoundException.class);

            // La unidad no llego a comprobarse contra ningun cliente: no hay unidad de la que
            // preguntar el area actual.
            verify(areaService, never()).findOwningClient(any());
        }

        /**
         * El area se comprueba antes que la unidad: por eso una unidad inexistente contra un area
         * cerrada responde 400 y no el 404 de la unidad. El orden de las dos primeras lineas de
         * {@code relocate} es lo que decide cual de los dos gana.
         */
        @Test
        @DisplayName("una unidad inexistente con area cerrada responde 400, porque el area se mira primero")
        void trasladarUnidadInexistenteConAreaCerrada() {
            UUID id = UUID.randomUUID();
            elAreaEsta(false);

            assertThatThrownBy(() -> service().relocate(new RelocateClientEquipmentCommand(id, AREA)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("cerrada");

            verify(unitPort, never()).findById(any());
        }

        /**
         * Deliberado y fragil: si alguien reordenara la comprobacion de cliente antes que la de
         * actividad, esta misma situacion pasaria a responder 409 en vez de 400. Fija el orden
         * actual: primero se rechaza el area cerrada, sin llegar a preguntar de quien es.
         */
        @Test
        @DisplayName("un area inactiva y de otro cliente responde cerrada, no conflicto de cliente")
        void areaInactivaYDeOtroClienteGanaLaInactividad() {
            elAreaEsta(false);

            assertThatThrownBy(() -> service().relocate(
                            new RelocateClientEquipmentCommand(UUID.randomUUID(), AREA)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .isNotInstanceOf(CrossClientRelocationException.class)
                    .hasMessageContaining("cerrada");

            verify(areaService, never()).findOwningClient(any());
        }
    }
}

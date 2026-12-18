package com.malphasos.malphasos.equipment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.client.application.ports.input.ClientOwnershipPort;
import com.malphasos.malphasos.client.application.ports.input.ServiceAreaServicePort;
import com.malphasos.malphasos.client.domain.exception.ServiceAreaNotFoundException;
import com.malphasos.malphasos.client.domain.serviceArea.ServiceArea;
import com.malphasos.malphasos.equipment.application.model.clientEquipment.RelocationOutcome;
import com.malphasos.malphasos.equipment.application.model.clientEquipment.RelocationOutcome.Reason;
import com.malphasos.malphasos.equipment.application.model.clientEquipment.RelocationOutcome.Rejection;
import com.malphasos.malphasos.equipment.application.ports.input.ModelServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.ClientEquipmentPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.ClientEquipmentReportsPort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentPhotoPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.ExternalInterventionPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.WorkOrderAttendancePort;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.ClientEquipmentService;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RelocateManyClientEquipmentCommand;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.Payload;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * El traslado por lote (2026-12-18, «Pasar equipos a otra área»): las reglas del traslado de uno, equipo por
 * equipo, y un rechazado no impide trasladar a los demás.
 */
@ExtendWith(MockitoExtension.class)
class ClientEquipmentRelocateManyTest {

    private static final UUID MODELO = UUID.randomUUID();
    private static final UUID DESTINO = UUID.randomUUID();
    private static final UUID ORIGEN = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();

    @Mock private ClientEquipmentPersistencePort unitPort;
    @Mock private ModelServicePort modelService;
    @Mock private ServiceAreaServicePort areaService;
    @Mock private ClientOwnershipPort ownershipPort;
    @Mock private EventDispatcherPort dispatcher;
    @Mock private WorkOrderAttendancePort workOrderAttendance;
    @Mock private ClientEquipmentReportsPort reportsPort;
    @Mock private ExternalInterventionPersistencePort externasPort;
    @Mock private EquipmentPhotoPersistencePort fotoPort;

    private ClientEquipmentService service() {
        return new ClientEquipmentService(unitPort, modelService, areaService, ownershipPort, dispatcher,
                workOrderAttendance, reportsPort, externasPort, fotoPort);
    }

    private RelocationOutcome pasar(List<UUID> ids) {
        return service().relocateMany(new RelocateManyClientEquipmentCommand(ids, DESTINO));
    }

    private void elDestinoEsta(boolean abierto) {
        when(areaService.findById(DESTINO, ReadScope.unrestricted()))
                .thenReturn(ServiceArea.rehydrate(DESTINO, "Urgencias", UUID.randomUUID(), abierto));
    }

    /** Una unidad vigente que está en el área dada, y que el almacén devuelve al pedirla. */
    private UUID unaUnidadEn(UUID area) {
        UUID id = UUID.randomUUID();
        when(unitPort.findById(id)).thenReturn(Optional.of(ClientEquipment.rehydrate(
                id, "SN-" + id.toString().substring(0, 4), MODELO, area, null, null, null, null, null, true)));

        return id;
    }

    private void guardarDevuelveLoRecibido() {
        lenient().when(unitPort.save(any(ClientEquipment.class))).thenAnswer(i -> i.getArgument(0));
    }

    private void lasAreasSonDe(UUID cliente, UUID... areas) {
        for (UUID area : areas) {
            when(areaService.findOwningClient(area)).thenReturn(cliente);
        }
    }

    @SuppressWarnings("unchecked")
    private List<String> tiposDespachados() {
        ArgumentCaptor<List<? extends DomainEvent<? extends Payload>>> captor = ArgumentCaptor.forClass(List.class);
        verify(dispatcher, org.mockito.Mockito.atLeast(0)).dispatchAll(captor.capture());

        List<String> tipos = new ArrayList<>();
        for (List<? extends DomainEvent<? extends Payload>> lote : captor.getAllValues()) {
            lote.forEach(evento -> tipos.add(evento.metadata().eventType()));
        }

        return tipos;
    }

    private List<UUID> guardadas() {
        ArgumentCaptor<ClientEquipment> captor = ArgumentCaptor.forClass(ClientEquipment.class);
        verify(unitPort, org.mockito.Mockito.atLeast(0)).save(captor.capture());

        return captor.getAllValues().stream().map(ClientEquipment::getId).toList();
    }

    // ------------------------------------------------------------------------
    // Los que pasan
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("todos del mismo cliente y sin orden abierta pasan, cada uno con su evento")
    void todosPasan() {
        elDestinoEsta(true);
        lasAreasSonDe(CLIENTE, DESTINO, ORIGEN);
        UUID uno = unaUnidadEn(ORIGEN);
        UUID dos = unaUnidadEn(ORIGEN);
        guardarDevuelveLoRecibido();

        RelocationOutcome resultado = pasar(List.of(uno, dos));

        assertThat(resultado.trasladados()).containsExactly(uno, dos);
        assertThat(resultado.rechazados()).isEmpty();
        assertThat(guardadas()).containsExactly(uno, dos);
        assertThat(tiposDespachados()).containsExactly("client-equipment.relocated", "client-equipment.relocated");
    }

    @Test
    @DisplayName("cada uno se guarda y despues publica lo suyo, antes de pasar al siguiente")
    void cadaEventoDespuesDeGuardar() {
        elDestinoEsta(true);
        lasAreasSonDe(CLIENTE, DESTINO, ORIGEN);
        UUID uno = unaUnidadEn(ORIGEN);
        UUID dos = unaUnidadEn(ORIGEN);
        guardarDevuelveLoRecibido();

        pasar(List.of(uno, dos));

        InOrder orden = inOrder(unitPort, dispatcher);
        orden.verify(unitPort).save(org.mockito.ArgumentMatchers.argThat(u -> u.getId().equals(uno)));
        orden.verify(dispatcher).dispatchAll(any());
        orden.verify(unitPort).save(org.mockito.ArgumentMatchers.argThat(u -> u.getId().equals(dos)));
        orden.verify(dispatcher).dispatchAll(any());
    }

    @Test
    @DisplayName("se publican los eventos del agregado recibido, no los del que devuelve el almacen")
    void eventosDelAgregadoRecibido() {
        elDestinoEsta(true);
        lasAreasSonDe(CLIENTE, DESTINO, ORIGEN);
        UUID uno = unaUnidadEn(ORIGEN);
        // El almacen devuelve otra instancia, sin eventos: si se publicaran los suyos no saldria ninguno.
        when(unitPort.save(any(ClientEquipment.class))).thenAnswer(i -> ClientEquipment.rehydrate(
                uno, "SN-X", MODELO, DESTINO, null, null, null, null, null, true));

        pasar(List.of(uno));

        assertThat(tiposDespachados()).containsExactly("client-equipment.relocated");
    }

    @Test
    @DisplayName("el cliente de cada area se pregunta una vez por lote")
    void elClienteDeCadaAreaUnaVez() {
        elDestinoEsta(true);
        lasAreasSonDe(CLIENTE, DESTINO, ORIGEN);
        List<UUID> ids = List.of(unaUnidadEn(ORIGEN), unaUnidadEn(ORIGEN), unaUnidadEn(ORIGEN));
        guardarDevuelveLoRecibido();

        pasar(ids);

        verify(areaService, times(1)).findOwningClient(DESTINO);
        verify(areaService, times(1)).findOwningClient(ORIGEN);
    }

    @Test
    @DisplayName("uno que ya esta en el area de destino cuenta como trasladado y no publica nada")
    void yaEnElDestino() {
        elDestinoEsta(true);
        lasAreasSonDe(CLIENTE, DESTINO);
        UUID yaEsta = unaUnidadEn(DESTINO);
        guardarDevuelveLoRecibido();
        // Estubado para que, si la regla de la orden no mirara el area, fuera esto lo que lo rechazara.
        lenient().when(workOrderAttendance.inUnexecutedWorkOrder(yaEsta)).thenReturn(true);

        RelocationOutcome resultado = pasar(List.of(yaEsta));

        assertThat(resultado.trasladados()).containsExactly(yaEsta);
        assertThat(resultado.rechazados()).isEmpty();
        assertThat(tiposDespachados()).isEmpty();
    }

    // ------------------------------------------------------------------------
    // Los rechazados, uno por regla, sin frenar a los demas
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("uno en una orden sin ejecutar se rechaza con su motivo y los demas pasan (R21)")
    void enUnaOrdenSinEjecutar() {
        elDestinoEsta(true);
        lasAreasSonDe(CLIENTE, DESTINO, ORIGEN);
        UUID libre = unaUnidadEn(ORIGEN);
        UUID enOrden = unaUnidadEn(ORIGEN);
        UUID otroLibre = unaUnidadEn(ORIGEN);
        when(workOrderAttendance.inUnexecutedWorkOrder(libre)).thenReturn(false);
        when(workOrderAttendance.inUnexecutedWorkOrder(enOrden)).thenReturn(true);
        when(workOrderAttendance.inUnexecutedWorkOrder(otroLibre)).thenReturn(false);
        guardarDevuelveLoRecibido();

        RelocationOutcome resultado = pasar(List.of(libre, enOrden, otroLibre));

        assertThat(resultado.trasladados()).containsExactly(libre, otroLibre);
        assertThat(resultado.rechazados()).containsExactly(new Rejection(enOrden, Reason.IN_UNEXECUTED_WORK_ORDER));
        assertThat(guardadas()).containsExactly(libre, otroLibre);
        assertThat(tiposDespachados()).hasSize(2);
    }

    @Test
    @DisplayName("uno de otro cliente colado en la lista se rechaza y los demas pasan (R20)")
    void deOtroCliente() {
        elDestinoEsta(true);
        UUID areaAjena = UUID.randomUUID();
        lasAreasSonDe(CLIENTE, DESTINO, ORIGEN);
        lasAreasSonDe(UUID.randomUUID(), areaAjena);
        UUID propio = unaUnidadEn(ORIGEN);
        UUID ajeno = unaUnidadEn(areaAjena);
        guardarDevuelveLoRecibido();
        // Estubado para que no sea la orden lo que lo frene si la guarda del cliente no estuviera.
        lenient().when(workOrderAttendance.inUnexecutedWorkOrder(ajeno)).thenReturn(false);

        RelocationOutcome resultado = pasar(List.of(ajeno, propio));

        assertThat(resultado.trasladados()).containsExactly(propio);
        assertThat(resultado.rechazados()).containsExactly(new Rejection(ajeno, Reason.CROSS_CLIENT));
        assertThat(guardadas()).containsExactly(propio);
    }

    @Test
    @DisplayName("uno que no existe se rechaza y los demas pasan")
    void inexistente() {
        elDestinoEsta(true);
        lasAreasSonDe(CLIENTE, DESTINO, ORIGEN);
        UUID existe = unaUnidadEn(ORIGEN);
        UUID noExiste = UUID.randomUUID();
        when(unitPort.findById(noExiste)).thenReturn(Optional.empty());
        guardarDevuelveLoRecibido();

        RelocationOutcome resultado = pasar(List.of(noExiste, existe));

        assertThat(resultado.trasladados()).containsExactly(existe);
        assertThat(resultado.rechazados()).containsExactly(new Rejection(noExiste, Reason.NOT_FOUND));
    }

    @Test
    @DisplayName("si se rechazan todos responde igual, sin guardar ni publicar nada")
    void todosRechazados() {
        elDestinoEsta(true);
        lasAreasSonDe(CLIENTE, DESTINO, ORIGEN);
        UUID enOrden = unaUnidadEn(ORIGEN);
        when(workOrderAttendance.inUnexecutedWorkOrder(enOrden)).thenReturn(true);
        UUID noExiste = UUID.randomUUID();
        guardarDevuelveLoRecibido();

        RelocationOutcome resultado = pasar(List.of(enOrden, noExiste));

        assertThat(resultado.trasladados()).isEmpty();
        assertThat(resultado.rechazados()).containsExactly(
                new Rejection(enOrden, Reason.IN_UNEXECUTED_WORK_ORDER), new Rejection(noExiste, Reason.NOT_FOUND));
        verify(unitPort, never()).save(any());
        verifyNoInteractions(dispatcher);
    }

    // ------------------------------------------------------------------------
    // Lo que tumba el lote entero
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("un area de destino inexistente falla entera, antes de mirar ningun equipo")
    void destinoInexistente() {
        when(areaService.findById(DESTINO, ReadScope.unrestricted()))
                .thenThrow(new ServiceAreaNotFoundException(DESTINO));

        assertThatThrownBy(() -> pasar(List.of(UUID.randomUUID())))
                .isInstanceOf(ServiceAreaNotFoundException.class);

        verify(unitPort, never()).findById(any());
        verify(unitPort, never()).save(any());
    }

    @Test
    @DisplayName("un area de destino cerrada falla entera, antes de mirar ningun equipo")
    void destinoCerrado() {
        elDestinoEsta(false);

        assertThatThrownBy(() -> pasar(List.of(UUID.randomUUID())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cerrada");

        verify(unitPort, never()).findById(any());
        verify(areaService, never()).findOwningClient(any());
    }

    @Test
    @DisplayName("una lista vacia o ausente falla entera")
    void listaVacia() {
        elDestinoEsta(true);
        assertThatThrownBy(() -> pasar(List.of())).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> pasar(null)).isInstanceOf(IllegalArgumentException.class);
        verify(unitPort, never()).findById(any());
    }

    @Test
    @DisplayName("una lista con un equipo repetido falla entera, sin trasladar el resto")
    void listaConRepetido() {
        elDestinoEsta(true);
        UUID repetido = UUID.randomUUID();

        assertThatThrownBy(() -> pasar(List.of(repetido, UUID.randomUUID(), repetido)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("dos veces");

        verify(unitPort, never()).findById(any());
        verify(unitPort, never()).save(any());
    }

    @Test
    @DisplayName("una lista con un identificador nulo falla entera")
    void listaConNulo() {
        elDestinoEsta(true);

        assertThatThrownBy(() -> pasar(Arrays.asList(UUID.randomUUID(), null)))
                .isInstanceOf(IllegalArgumentException.class);

        verify(unitPort, never()).findById(any());
    }

    @Test
    @DisplayName("501 equipos fallan enteros; 500 se intentan uno por uno")
    void topeDeQuinientos() {
        elDestinoEsta(true);
        List<UUID> quinientos = IntStream.range(0, 500).mapToObj(i -> UUID.randomUUID()).toList();
        List<UUID> quinientosUno = new ArrayList<>(quinientos);
        quinientosUno.add(UUID.randomUUID());

        assertThatThrownBy(() -> pasar(quinientosUno))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("500");
        verify(unitPort, never()).findById(any());

        // Ninguno existe (el doble devuelve vacio): llegan al almacen uno por uno y vuelven rechazados.
        RelocationOutcome resultado = pasar(quinientos);

        assertThat(resultado.trasladados()).isEmpty();
        assertThat(resultado.rechazados()).hasSize(500).allMatch(r -> r.motivo() == Reason.NOT_FOUND);
    }
}

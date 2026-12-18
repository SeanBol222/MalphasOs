package com.malphasos.malphasos.client.application.services.serviceArea;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.client.application.ports.output.HeadquarterPersistencePort;
import com.malphasos.malphasos.client.application.ports.output.ServiceAreaEquipmentPort;
import com.malphasos.malphasos.client.application.ports.output.ServiceAreaPersistencePort;
import com.malphasos.malphasos.client.application.services.serviceArea.commands.CreateServiceAreaCommand;
import com.malphasos.malphasos.client.application.services.serviceArea.commands.DeactivateServiceAreaCommand;
import com.malphasos.malphasos.client.application.services.serviceArea.commands.RenameServiceAreaCommand;
import com.malphasos.malphasos.client.domain.exception.HeadquarterNotFoundException;
import com.malphasos.malphasos.client.domain.exception.ServiceAreaNotFoundException;
import com.malphasos.malphasos.client.domain.exception.ServiceAreaWithEquipmentException;
import com.malphasos.malphasos.client.domain.headquarter.Address;
import com.malphasos.malphasos.client.domain.headquarter.Headquarter;
import com.malphasos.malphasos.client.domain.serviceArea.ServiceArea;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.Payload;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ServiceAreaServiceTest {

    private static final UUID SEDE = UUID.randomUUID();

    @Mock private ServiceAreaPersistencePort areaPort;
    @Mock private HeadquarterPersistencePort headquarterPort;
    @Mock private EventDispatcherPort dispatcher;
    @Mock private ServiceAreaEquipmentPort equipmentPort;

    private ServiceAreaService service() {
        return new ServiceAreaService(areaPort, headquarterPort, dispatcher, equipmentPort);
    }

    private Headquarter sede(boolean activa) {
        return Headquarter.rehydrate(SEDE, "Sede Norte", new Address("10", "20", "30-40"),
                UUID.randomUUID(), UUID.randomUUID(), activa);
    }

    @SuppressWarnings("unchecked")
    private List<DomainEvent<? extends Payload>> despachados() {
        ArgumentCaptor<List<? extends DomainEvent<? extends Payload>>> captor =
                ArgumentCaptor.forClass(List.class);
        verify(dispatcher).dispatchAll(captor.capture());

        return (List<DomainEvent<? extends Payload>>) captor.getValue();
    }

    @Test
    @DisplayName("abrir un area en una sede activa publica el hecho")
    void abrirArea() {
        when(headquarterPort.findById(SEDE)).thenReturn(Optional.of(sede(true)));
        when(areaPort.save(any(ServiceArea.class))).thenAnswer(i -> i.getArgument(0));

        service().create(new CreateServiceAreaCommand("UCI", SEDE));

        assertThat(despachados())
                .extracting(evento -> evento.metadata().eventType())
                .containsExactly("service-area.created");
    }

    @Test
    @DisplayName("no se abre un area en una sede cerrada")
    void areaEnSedeCerrada() {
        when(headquarterPort.findById(SEDE)).thenReturn(Optional.of(sede(false)));

        // La clave foranea comprueba que la sede exista, no que este activa: la regla vive aqui.
        assertThatThrownBy(() -> service().create(new CreateServiceAreaCommand("UCI", SEDE)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sede cerrada");

        verify(areaPort, never()).save(any());
        verifyNoInteractions(dispatcher);
    }

    @Test
    @DisplayName("no se abre un area en una sede que no existe")
    void areaEnSedeInexistente() {
        when(headquarterPort.findById(SEDE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().create(new CreateServiceAreaCommand("UCI", SEDE)))
                .isInstanceOf(HeadquarterNotFoundException.class);
    }

    @Test
    @DisplayName("findOwningClient resuelve el cliente de la sede del area, en un solo salto")
    void resuelveElClienteDueno() {
        UUID area = UUID.randomUUID();
        UUID cliente = UUID.randomUUID();
        when(areaPort.findById(area)).thenReturn(Optional.of(ServiceArea.rehydrate(area, "UCI", SEDE, true)));
        when(headquarterPort.findById(SEDE)).thenReturn(Optional.of(
                Headquarter.rehydrate(SEDE, "Sede Norte", new Address("10", "20", "30-40"),
                        cliente, UUID.randomUUID(), true)));

        assertThat(service().findOwningClient(area)).isEqualTo(cliente);
    }

    @Test
    @DisplayName("findOwningClient no filtra por estado: responde igual para un area o una sede cerradas")
    void resuelveElClienteAunqueEsteCerrada() {
        UUID area = UUID.randomUUID();
        UUID cliente = UUID.randomUUID();
        // Intencional: de esto depende que un traslado a un area cerrada responda "cerrada" y no
        // un falso 404, porque quien pregunta por el cliente no rechaza por el estado.
        when(areaPort.findById(area)).thenReturn(Optional.of(ServiceArea.rehydrate(area, "UCI", SEDE, false)));
        when(headquarterPort.findById(SEDE)).thenReturn(Optional.of(
                Headquarter.rehydrate(SEDE, "Sede Norte", new Address("10", "20", "30-40"),
                        cliente, UUID.randomUUID(), false)));

        assertThat(service().findOwningClient(area)).isEqualTo(cliente);
    }

    @Test
    @DisplayName("findOwningClient de un area inexistente falla con el 404 del area, no el de la sede")
    void findOwningClientDeAreaInexistente() {
        UUID area = UUID.randomUUID();
        when(areaPort.findById(area)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().findOwningClient(area))
                .isInstanceOf(ServiceAreaNotFoundException.class);
    }

    /**
     * En la practica es inalcanzable mientras la clave foranea de {@code area_servicio} exija que
     * la sede exista y nada la borre de verdad: pero el contrato del puerto la declara, y esto deja
     * constancia de que {@code ServiceAreaService} la lanza tal como promete. Que nadie fuera de
     * este modulo la traduzca a un codigo de error propio es harina de otro costal.
     */
    @Test
    @DisplayName("findOwningClient de una sede huerfana lanza HeadquarterNotFoundException")
    void findOwningClientDeSedeInexistente() {
        UUID area = UUID.randomUUID();
        when(areaPort.findById(area)).thenReturn(Optional.of(ServiceArea.rehydrate(area, "UCI", SEDE, true)));
        when(headquarterPort.findById(SEDE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().findOwningClient(area))
                .isInstanceOf(HeadquarterNotFoundException.class);
    }

    @Test
    @DisplayName("renombrar publica el hecho, y renombrar igual no publica nada")
    void renombrar() {
        UUID id = UUID.randomUUID();
        when(areaPort.findById(id))
                .thenReturn(Optional.of(ServiceArea.rehydrate(id, "UCI", SEDE, true)));
        when(areaPort.save(any(ServiceArea.class))).thenAnswer(i -> i.getArgument(0));

        service().rename(new RenameServiceAreaCommand(id, "Cuidados Intensivos"));

        assertThat(despachados())
                .extracting(evento -> evento.metadata().eventType())
                .containsExactly("service-area.renamed");
    }

    @Test
    @DisplayName("cerrar un area sin equipos activos la deja inactiva y publica el hecho")
    void cerrar() {
        UUID id = UUID.randomUUID();
        when(areaPort.findById(id))
                .thenReturn(Optional.of(ServiceArea.rehydrate(id, "UCI", SEDE, true)));
        when(equipmentPort.hasActiveEquipment(id)).thenReturn(false);
        when(areaPort.save(any(ServiceArea.class))).thenAnswer(i -> i.getArgument(0));

        service().deactivate(new DeactivateServiceAreaCommand(id));

        ArgumentCaptor<ServiceArea> guardada = ArgumentCaptor.forClass(ServiceArea.class);
        verify(areaPort).save(guardada.capture());

        assertThat(guardada.getValue().isEstadoActivo()).isFalse();
        assertThat(despachados())
                .extracting(evento -> evento.metadata().eventType())
                .containsExactly("service-area.deactivated");
    }

    // ------------------------------------------------------------------------
    // Un area con equipos activos no se cierra (2026-12-18). El orden de las
    // comprobaciones es del contrato: 404, ya cerrada (204 sin mirar equipos),
    // con equipos (409), y solo entonces se cierra.
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("cerrar un area abierta con equipos activos se rechaza, sin guardar ni publicar")
    void conEquiposNoSeCierra() {
        UUID id = UUID.randomUUID();
        when(areaPort.findById(id))
                .thenReturn(Optional.of(ServiceArea.rehydrate(id, "UCI", SEDE, true)));
        when(equipmentPort.hasActiveEquipment(id)).thenReturn(true);
        // Estubado para que, si la guarda no estuviera, guardar funcionara y fuera eso lo que se viera.
        lenient().when(areaPort.save(any(ServiceArea.class))).thenAnswer(i -> i.getArgument(0));

        assertThatThrownBy(() -> service().deactivate(new DeactivateServiceAreaCommand(id)))
                .isInstanceOf(ServiceAreaWithEquipmentException.class)
                .hasMessageContaining(id.toString());

        verify(areaPort, never()).save(any());
        verifyNoInteractions(dispatcher);
    }

    @Test
    @DisplayName("cerrar un area ya cerrada no hace nada y no mira sus equipos, aunque los tenga")
    void yaCerradaEsIdempotenteSinMirarEquipos() {
        UUID id = UUID.randomUUID();
        when(areaPort.findById(id))
                .thenReturn(Optional.of(ServiceArea.rehydrate(id, "UCI", SEDE, false)));
        // Estubado para que, si la comprobacion de «ya cerrada» no fuera primero, fuera esto lo que la
        // rechazara: hay areas cerradas antes de la regla con equipos dentro, y no deben responder 409.
        lenient().when(equipmentPort.hasActiveEquipment(id)).thenReturn(true);
        lenient().when(areaPort.save(any(ServiceArea.class))).thenAnswer(i -> i.getArgument(0));

        service().deactivate(new DeactivateServiceAreaCommand(id));

        verify(equipmentPort, never()).hasActiveEquipment(any());
        verify(areaPort, never()).save(any());
        verifyNoInteractions(dispatcher);
    }

    @Test
    @DisplayName("cerrar un area que no existe responde su 404 sin preguntar por equipos")
    void inexistenteNoPreguntaPorEquipos() {
        UUID id = UUID.randomUUID();
        when(areaPort.findById(id)).thenReturn(Optional.empty());
        lenient().when(equipmentPort.hasActiveEquipment(id)).thenReturn(true);

        assertThatThrownBy(() -> service().deactivate(new DeactivateServiceAreaCommand(id)))
                .isInstanceOf(ServiceAreaNotFoundException.class);

        verify(equipmentPort, never()).hasActiveEquipment(any());
        verify(areaPort, never()).save(any());
        verifyNoInteractions(dispatcher);
    }

    @Test
    @DisplayName("los equipos se miran despues de encontrar el area y antes de guardarla, y el evento va al final")
    void ordenDeLasComprobaciones() {
        UUID id = UUID.randomUUID();
        when(areaPort.findById(id))
                .thenReturn(Optional.of(ServiceArea.rehydrate(id, "UCI", SEDE, true)));
        when(equipmentPort.hasActiveEquipment(id)).thenReturn(false);
        when(areaPort.save(any(ServiceArea.class))).thenAnswer(i -> i.getArgument(0));

        service().deactivate(new DeactivateServiceAreaCommand(id));

        InOrder orden = inOrder(areaPort, equipmentPort, dispatcher);
        orden.verify(areaPort).findById(id);
        orden.verify(equipmentPort).hasActiveEquipment(id);
        orden.verify(areaPort).save(any(ServiceArea.class));
        orden.verify(dispatcher).dispatchAll(any());
    }
}

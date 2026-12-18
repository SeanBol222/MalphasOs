package com.malphasos.malphasos.client.application.services.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.client.application.ports.output.ClientPersistencePort;
import com.malphasos.malphasos.client.application.services.client.commands.AddClientEmailCommand;
import com.malphasos.malphasos.client.application.services.client.commands.AddClientPhoneCommand;
import com.malphasos.malphasos.client.application.services.client.commands.AppointSupervisorCommand;
import com.malphasos.malphasos.client.application.services.client.commands.ChooseDocumentContactsCommand;
import com.malphasos.malphasos.client.application.services.client.commands.CreateClientCommand;
import com.malphasos.malphasos.client.application.services.client.commands.UpdateClientCommand;
import com.malphasos.malphasos.client.application.services.client.commands.DeactivateClientCommand;
import com.malphasos.malphasos.client.application.services.client.commands.RemoveClientEmailCommand;
import com.malphasos.malphasos.client.application.services.client.commands.RemoveClientPhoneCommand;
import com.malphasos.malphasos.client.domain.client.Client;
import com.malphasos.malphasos.client.domain.client.IdentificationType;
import com.malphasos.malphasos.client.domain.exception.ClientNotFoundException;
import com.malphasos.malphasos.client.domain.exception.SupervisorPersonTypeException;
import com.malphasos.malphasos.person.application.model.communication.PersonCommunicationResponse;
import com.malphasos.malphasos.person.domain.person.PersonType;
import com.malphasos.malphasos.person.application.ports.input.PersonCommunicationPort;
import com.malphasos.malphasos.person.domain.exception.PersonNotFoundException;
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
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ClientServiceTest {

    @Mock private ClientPersistencePort persistencePort;
    @Mock private PersonCommunicationPort personCommunicationPort;
    @Mock private EventDispatcherPort dispatcher;

    private ClientService service() {
        return new ClientService(persistencePort, personCommunicationPort, dispatcher);
    }

    private Client unCliente(UUID id) {
        return unCliente(id, "Hospital Central", "CLI");
    }

    private Client unCliente(UUID id, String razonSocial, String sigla) {
        return Client.rehydrate(id, "900123456", IdentificationType.NIT_JURIDICO,
                razonSocial, sigla, null, true, List.of(), List.of(), List.of());
    }

    @SuppressWarnings("unchecked")
    private List<DomainEvent<? extends Payload>> despachados() {
        ArgumentCaptor<List<? extends DomainEvent<? extends Payload>>> captor =
                ArgumentCaptor.forClass(List.class);
        verify(dispatcher).dispatchAll(captor.capture());

        return (List<DomainEvent<? extends Payload>>) captor.getValue();
    }

    @Test
    @DisplayName("crear persiste el cliente y publica el hecho, en ese orden")
    void crear() {
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        service().create(new CreateClientCommand(
                "900123456", IdentificationType.NIT_JURIDICO, "Hospital Central", null));

        InOrder orden = Mockito.inOrder(persistencePort, dispatcher);
        orden.verify(persistencePort).save(any(Client.class));
        orden.verify(dispatcher).dispatchAll(any());

        assertThat(despachados())
                .extracting(evento -> evento.metadata().eventType())
                .containsExactly("client.created");
    }

    @Test
    @DisplayName("el alta toma el candado y despues busca la primera sigla libre: CDN ocupada, CDN2")
    void crearDesempataLaSigla() {
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));
        when(persistencePort.existsBySigla("CDN")).thenReturn(true);
        when(persistencePort.existsBySigla("CDN2")).thenReturn(false);

        Client creado = service().create(new CreateClientCommand(
                "900123456", IdentificationType.NIT_JURIDICO, "Clinica Dermatologica del Norte", null));

        assertThat(creado.getSigla()).isEqualTo("CDN2");
        // El candado ANTES de mirar: si se tomara despues, dos altas a la vez verian libre la misma.
        InOrder orden = Mockito.inOrder(persistencePort);
        orden.verify(persistencePort).lockAcronymAllocation();
        orden.verify(persistencePort).existsBySigla("CDN");
    }

    @Test
    @DisplayName("cambiar la razon social recalcula las siglas, desempatadas, con el candado antes de mirar")
    void razonSocialNuevaRecalculaLasSiglas() {
        UUID id = UUID.randomUUID();
        when(persistencePort.findById(id)).thenReturn(Optional.of(unCliente(id)));
        when(persistencePort.existsBySigla("CDN")).thenReturn(true);
        when(persistencePort.existsBySigla("CDN2")).thenReturn(false);
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        Client editado = service().update(
                new UpdateClientCommand(id, "Clinica Dermatologica del Norte", null));

        assertThat(editado.getSigla()).isEqualTo("CDN2");
        InOrder orden = Mockito.inOrder(persistencePort);
        orden.verify(persistencePort).lockAcronymAllocation();
        orden.verify(persistencePort).existsBySigla("CDN");
    }

    @Test
    @DisplayName("si la razon social nueva da la misma base, las siglas se quedan con su numero")
    void mismaBaseConservaLasSiglas() {
        UUID id = UUID.randomUUID();
        when(persistencePort.findById(id))
                .thenReturn(Optional.of(unCliente(id, "Clinica Dermatologica del Norte", "CDN2")));
        // Estubado aunque no deba consultarse: si se recalculara, «CDN» libre la dejaria en CDN.
        lenient().when(persistencePort.existsBySigla("CDN")).thenReturn(false);
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        Client editado = service().update(
                new UpdateClientCommand(id, "Clínica Dermatológica del Norte", null));

        assertThat(editado.getRazonSocial()).isEqualTo("Clínica Dermatológica del Norte");
        assertThat(editado.getSigla()).isEqualTo("CDN2");
    }

    @Test
    @DisplayName("la misma razon social con otro pais no toca las siglas, aunque no salgan de ella")
    void mismaRazonSocialNoRecalcula() {
        UUID id = UUID.randomUUID();
        // «CLI» no sale de «Hospital Central» (daria HCE): es una corregida a mano antes de la regla.
        when(persistencePort.findById(id)).thenReturn(Optional.of(unCliente(id)));
        lenient().when(persistencePort.existsBySigla("HCE")).thenReturn(false);
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        Client editado = service().update(new UpdateClientCommand(id, "Hospital Central", UUID.randomUUID()));

        assertThat(editado.getSigla()).isEqualTo("CLI");
    }

    @Test
    @DisplayName("sin razon social en la peticion no se toma el candado de las siglas")
    void soloElPaisNoTomaElCandado() {
        UUID id = UUID.randomUUID();
        when(persistencePort.findById(id)).thenReturn(Optional.of(unCliente(id)));
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        assertThat(service().update(new UpdateClientCommand(id, null, UUID.randomUUID())).getSigla())
                .isEqualTo("CLI");
        verify(persistencePort, never()).lockAcronymAllocation();
    }

    @Test
    @DisplayName("si el almacen falla no se publica nada")
    void fallarAlPersistirNoPublica() {
        when(persistencePort.save(any(Client.class))).thenThrow(new RuntimeException("caida"));

        assertThatThrownBy(() -> service().create(new CreateClientCommand(
                        "900123456", IdentificationType.CC, "Hospital", null)))
                .isInstanceOf(RuntimeException.class);

        verifyNoInteractions(dispatcher);
    }

    private static PersonCommunicationResponse persona(UUID id, PersonType tipo) {
        return PersonCommunicationResponse.builder()
                .identificador(id).primerNombre("Ana").primerApellido("Gómez")
                .tipoPersona(tipo).estadoActivo(true).build();
    }

    @Test
    @DisplayName("nombrar supervisor comprueba antes que la persona exista y sea SUPERVISOR")
    void nombrarSupervisorCompruebaLaPersona() {
        UUID cliente = UUID.randomUUID();
        UUID persona = UUID.randomUUID();

        when(personCommunicationPort.findById(persona)).thenReturn(persona(persona, PersonType.SUPERVISOR));
        when(persistencePort.findById(cliente)).thenReturn(Optional.of(unCliente(cliente)));
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        Client guardado = service().appointSupervisor(new AppointSupervisorCommand(cliente, persona, "Médico"));

        assertThat(guardado.getSupervisores()).singleElement()
                .satisfies(supervisor -> assertThat(supervisor.cargo()).isEqualTo("Médico"));
        assertThat(despachados())
                .extracting(evento -> evento.metadata().eventType())
                .containsExactly("client.supervisor-appointed");
    }

    @Test
    @DisplayName("si la persona no existe no se toca el cliente")
    void personaInexistente() {
        UUID cliente = UUID.randomUUID();
        UUID persona = UUID.randomUUID();

        when(personCommunicationPort.findById(persona))
                .thenThrow(new PersonNotFoundException("No existe"));

        assertThatThrownBy(() ->
                        service().appointSupervisor(new AppointSupervisorCommand(cliente, persona, null)))
                .isInstanceOf(PersonNotFoundException.class);

        verify(persistencePort, never()).save(any());
        verifyNoInteractions(dispatcher);
    }

    @Test
    @DisplayName("un ingeniero o un administrador no se nombran supervisores: aprobarían su propio trabajo")
    void soloUnSupervisorSupervisa() {
        UUID cliente = UUID.randomUUID();
        // Estubado para que, sin la regla, el nombramiento saliera bien y la prueba fallara por eso.
        lenient().when(persistencePort.findById(cliente)).thenReturn(Optional.of(unCliente(cliente)));
        lenient().when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        for (PersonType tipo : List.of(PersonType.ENGINEER, PersonType.ADMIN, PersonType.SUPER_ADMIN)) {
            UUID persona = UUID.randomUUID();
            when(personCommunicationPort.findById(persona)).thenReturn(persona(persona, tipo));

            assertThatThrownBy(() ->
                            service().appointSupervisor(new AppointSupervisorCommand(cliente, persona, null)))
                    .isInstanceOf(SupervisorPersonTypeException.class)
                    .hasMessageContaining(tipo.name());
        }

        verify(persistencePort, never()).save(any());
        verifyNoInteractions(dispatcher);
    }

    @Test
    @DisplayName("cambiar el cargo no vuelve a preguntar por la persona: ya es supervisora")
    void cambiarCargo() {
        UUID cliente = UUID.randomUUID();
        UUID persona = UUID.randomUUID();
        Client conSupervisor = unCliente(cliente);
        conSupervisor.appointSupervisor(persona, null);
        when(persistencePort.findById(cliente)).thenReturn(Optional.of(conSupervisor));
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        Client guardado = service().changeSupervisorTitle(new AppointSupervisorCommand(cliente, persona, "Médico"));

        assertThat(guardado.getSupervisores()).singleElement()
                .satisfies(supervisor -> assertThat(supervisor.cargo()).isEqualTo("Médico"));
        verifyNoInteractions(personCommunicationPort);
    }

    @Test
    @DisplayName("agregar un correo guarda el cliente pero no publica nada")
    void agregarCorreo() {
        UUID id = UUID.randomUUID();
        when(persistencePort.findByIdForUpdate(id)).thenReturn(Optional.of(unCliente(id)));
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        service().addEmail(new AddClientEmailCommand(id, "contacto@hospital.com"));

        verify(persistencePort).save(any(Client.class));
        assertThat(despachados()).isEmpty();
    }

    @Test
    @DisplayName("retirar deja el cliente inactivo y publica el hecho")
    void retirar() {
        UUID id = UUID.randomUUID();
        when(persistencePort.findById(id)).thenReturn(Optional.of(unCliente(id)));
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        service().deactivate(new DeactivateClientCommand(id));

        ArgumentCaptor<Client> guardado = ArgumentCaptor.forClass(Client.class);
        verify(persistencePort).save(guardado.capture());

        assertThat(guardado.getValue().isEstadoActivo()).isFalse();
        assertThat(despachados())
                .extracting(evento -> evento.metadata().eventType())
                .containsExactly("client.deactivated");
    }

    @Test
    @DisplayName("operar sobre un cliente que no existe falla antes de tocar nada")
    void clienteInexistente() {
        UUID id = UUID.randomUUID();
        when(persistencePort.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().deactivate(new DeactivateClientCommand(id)))
                .isInstanceOf(ClientNotFoundException.class);

        verify(persistencePort, never()).save(any());
        verifyNoInteractions(dispatcher);
    }

    @Test
    @DisplayName("escoger los contactos de los documentos aplica la eleccion al cliente y lo guarda (V76)")
    void escogerContactos() {
        UUID id = UUID.randomUUID();
        Client cliente = unCliente(id);
        UUID telefono = cliente.addPhone("6011111111").getId();
        cliente.addPhone("6012222222");
        when(persistencePort.findByIdForUpdate(id)).thenReturn(Optional.of(cliente));
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        Client guardado = service().chooseDocumentContacts(
                new ChooseDocumentContactsCommand(id, List.of(telefono), List.of()));

        ArgumentCaptor<Client> aGuardar = ArgumentCaptor.forClass(Client.class);
        verify(persistencePort).save(aGuardar.capture());
        assertThat(aGuardar.getValue().documentPhones()).singleElement()
                .satisfies(t -> assertThat(t.getId()).isEqualTo(telefono));
        assertThat(guardado.documentPhones()).hasSize(1);
        // Sin evento: es contabilidad interna del cliente, como anadir un contacto.
        assertThat(despachados()).isEmpty();
    }

    @Test
    @DisplayName("una eleccion que no vale no guarda nada (V76)")
    void eleccionInvalidaNoGuarda() {
        UUID id = UUID.randomUUID();
        when(persistencePort.findByIdForUpdate(id)).thenReturn(Optional.of(unCliente(id)));

        assertThatThrownBy(() -> service().chooseDocumentContacts(
                        new ChooseDocumentContactsCommand(id, List.of(UUID.randomUUID()), List.of())))
                .isInstanceOf(IllegalArgumentException.class);

        verify(persistencePort, never()).save(any());
    }

    @Test
    @DisplayName("escoger en un cliente que no existe responde que no existe (V76)")
    void escogerEnClienteInexistente() {
        UUID id = UUID.randomUUID();
        when(persistencePort.findByIdForUpdate(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().chooseDocumentContacts(
                        new ChooseDocumentContactsCommand(id, List.of(), List.of())))
                .isInstanceOf(ClientNotFoundException.class);
    }

    /**
     * Las escrituras de los contactos leen el cliente con su fila bloqueada (V76), y solo ellas: sin el bloqueo, un
     * retiro simultáneo del contacto que se escoge quedaba deshecho. Lo que pasa con dos transacciones de verdad lo
     * prueba {@code ClientContactsConcurrencyTest}; aquí, que cada una toma el camino bloqueado.
     */
    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {
        "anadir correo", "retirar correo", "anadir telefono", "retirar telefono", "escoger"})
    @DisplayName("cada escritura de contactos lee el cliente bloqueado, no con la lectura de siempre (V76)")
    void contactosConLaFilaBloqueada(String escritura) {
        UUID id = UUID.randomUUID();
        Client cliente = unCliente(id);
        UUID correo = cliente.addEmail("uno@ejemplo.test").getId();
        UUID telefono = cliente.addPhone("6011111111").getId();
        when(persistencePort.findByIdForUpdate(id)).thenReturn(Optional.of(cliente));
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        switch (escritura) {
            case "anadir correo" -> service().addEmail(new AddClientEmailCommand(id, "dos@ejemplo.test"));
            case "retirar correo" -> service().removeEmail(new RemoveClientEmailCommand(id, correo));
            case "anadir telefono" -> service().addPhone(new AddClientPhoneCommand(id, "6012222222"));
            case "retirar telefono" -> service().removePhone(new RemoveClientPhoneCommand(id, telefono));
            default -> service().chooseDocumentContacts(
                    new ChooseDocumentContactsCommand(id, List.of(telefono), List.of(correo)));
        }

        verify(persistencePort).findByIdForUpdate(id);
        verify(persistencePort, never()).findById(any());
    }

    @Test
    @DisplayName("cambiar los datos del cliente no bloquea su fila: solo las escrituras de contactos (V76)")
    void loDemasNoBloquea() {
        UUID id = UUID.randomUUID();
        when(persistencePort.findById(id)).thenReturn(Optional.of(unCliente(id)));
        when(persistencePort.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        service().deactivate(new DeactivateClientCommand(id));

        verify(persistencePort, never()).findByIdForUpdate(any());
    }
}

package com.malphasos.malphasos.client.application.services.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.client.application.ports.input.ClientDocumentContactsPort.DocumentContactsOf;
import com.malphasos.malphasos.client.application.ports.output.ClientPersistencePort;
import com.malphasos.malphasos.client.domain.client.Client;
import com.malphasos.malphasos.client.domain.client.IdentificationType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Lo que el informe cerrado pregunta al módulo de clientes para imprimirse con los contactos de hoy (V76). */
@ExtendWith(MockitoExtension.class)
class ClientDocumentContactsServiceTest {

    @Mock private ClientPersistencePort persistencePort;

    private ClientDocumentContactsService service() {
        return new ClientDocumentContactsService(persistencePort);
    }

    private Client unCliente() {
        return Client.create("900765432", IdentificationType.NIT_JURIDICO, "Clinica de prueba", null);
    }

    @Test
    @DisplayName("da los escogidos de cada clase, en su orden y como textos")
    void escogidos() {
        Client cliente = unCliente();
        cliente.addPhone("6011111111");
        UUID segundo = cliente.addPhone("6012222222").getId();
        UUID tercero = cliente.addPhone("6013333333").getId();
        cliente.addEmail("uno@ejemplo.test");
        UUID correo = cliente.addEmail("dos@ejemplo.test").getId();
        cliente.chooseDocumentContacts(List.of(tercero, segundo), List.of(correo));
        when(persistencePort.findById(cliente.getId())).thenReturn(Optional.of(cliente));

        assertThat(service().contactsOf(cliente.getId())).contains(
                new DocumentContactsOf(List.of("6012222222", "6013333333"), List.of("dos@ejemplo.test")));
    }

    @Test
    @DisplayName("sin eleccion da los dos primeros vigentes de cada clase")
    void sinEleccion() {
        Client cliente = unCliente();
        UUID retirado = cliente.addPhone("6010000000").getId();
        cliente.addPhone("6011111111");
        cliente.addPhone("6012222222");
        cliente.addPhone("6013333333");
        cliente.removePhone(retirado);
        cliente.addEmail("uno@ejemplo.test");
        when(persistencePort.findById(cliente.getId())).thenReturn(Optional.of(cliente));

        assertThat(service().contactsOf(cliente.getId())).contains(
                new DocumentContactsOf(List.of("6011111111", "6012222222"), List.of("uno@ejemplo.test")));
    }

    @Test
    @DisplayName("un cliente retirado sigue dando sus contactos: sus informes se siguen imprimiendo")
    void clienteRetirado() {
        Client cliente = unCliente();
        cliente.addPhone("6011111111");
        cliente.deactivate();
        when(persistencePort.findById(cliente.getId())).thenReturn(Optional.of(cliente));

        assertThat(service().contactsOf(cliente.getId())).contains(
                new DocumentContactsOf(List.of("6011111111"), List.of()));
    }

    @Test
    @DisplayName("un cliente que no existe da vacio, y quien imprime conserva lo congelado")
    void clienteInexistente() {
        UUID id = UUID.randomUUID();
        when(persistencePort.findById(id)).thenReturn(Optional.empty());

        assertThat(service().contactsOf(id)).isEmpty();
    }
}

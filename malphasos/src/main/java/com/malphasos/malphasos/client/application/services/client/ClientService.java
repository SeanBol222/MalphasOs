package com.malphasos.malphasos.client.application.services.client;

import com.malphasos.malphasos.client.application.ports.input.ClientServicePort;
import com.malphasos.malphasos.client.application.ports.output.ClientPersistencePort;
import com.malphasos.malphasos.client.application.services.client.commands.AddClientEmailCommand;
import com.malphasos.malphasos.client.application.services.client.commands.AddClientPhoneCommand;
import com.malphasos.malphasos.client.application.services.client.commands.AppointSupervisorCommand;
import com.malphasos.malphasos.client.application.services.client.commands.ChooseDocumentContactsCommand;
import com.malphasos.malphasos.client.application.services.client.commands.CreateClientCommand;
import com.malphasos.malphasos.client.application.services.client.commands.DeactivateClientCommand;
import com.malphasos.malphasos.client.application.services.client.commands.RemoveClientEmailCommand;
import com.malphasos.malphasos.client.application.services.client.commands.RemoveClientPhoneCommand;
import com.malphasos.malphasos.client.application.services.client.commands.RemoveSupervisorCommand;
import com.malphasos.malphasos.client.application.services.client.commands.UpdateClientCommand;
import com.malphasos.malphasos.client.domain.client.Client;
import com.malphasos.malphasos.client.domain.client.ClientAcronym;
import com.malphasos.malphasos.client.domain.exception.ClientNotFoundException;
import com.malphasos.malphasos.client.domain.exception.SupervisorPersonTypeException;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.person.application.model.communication.PersonCommunicationResponse;
import com.malphasos.malphasos.person.application.ports.input.PersonCommunicationPort;
import com.malphasos.malphasos.person.domain.person.PersonType;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orquesta los casos de uso de clientes: recupera el agregado, le pide el cambio, lo persiste y
 * publica lo que registró. Los eventos salen después de guardar, de modo que nunca se anuncia un
 * cambio que la base terminó rechazando.
 *
 * <p>Para nombrar un supervisor consulta el módulo de personas a través de
 * {@link PersonCommunicationPort}, el contrato que ese módulo publica hacia los demás. Es la primera
 * vez que un módulo de MalphasOS habla con otro. Podría dejarse en manos de la clave foránea, pero
 * entonces el llamante recibiría un conflicto de integridad genérico en lugar de "esa persona no
 * existe".
 */
@Service
@RequiredArgsConstructor
public class ClientService implements ClientServicePort {

    private final ClientPersistencePort clientPersistencePort;
    private final PersonCommunicationPort personCommunicationPort;
    private final EventDispatcherPort eventDispatcherPort;

    @Override
    @Transactional(readOnly = true)
    public List<Client> findAll(ReadScope alcance) {
        if (alcance.coversEverything()) {
            return clientPersistencePort.findAll();
        }

        return clientPersistencePort.findAllByIds(alcance.visibleClients());
    }

    /**
     * Un cliente fuera del alcance se responde como inexistente, y se responde <b>sin consultar la
     * base</b>: el alcance se comprueba antes, de modo que ni siquiera se averigua si esa fila está.
     */
    @Override
    @Transactional(readOnly = true)
    public Client findById(UUID id, ReadScope alcance) {
        if (!alcance.covers(id)) {
            throw new ClientNotFoundException(id);
        }

        return clientPersistencePort.findById(id).orElseThrow(() -> new ClientNotFoundException(id));
    }

    @Override
    @Transactional
    public Client create(CreateClientCommand command) {
        // La sigla se genera de la razon social y se desempata contra las que ya existen. El candado
        // va antes de mirar cuales existen: sin el, dos altas a la vez verian libre la misma.
        clientPersistencePort.lockAcronymAllocation();
        String base = ClientAcronym.base(command.razonSocial());

        return persistAndPublish(Client.create(
                command.documento(),
                command.tipoIdentificacion(),
                command.razonSocial(),
                command.idPais(),
                siglaLibre(base)));
    }

    /** «CDN», y si esta ocupada «CDN2», «CDN3»... hasta encontrar una libre. */
    private String siglaLibre(String base) {
        int numero = 1;
        while (clientPersistencePort.existsBySigla(ClientAcronym.conDesempate(base, numero))) {
            numero++;
        }

        return ClientAcronym.conDesempate(base, numero);
    }

    @Override
    @Transactional
    public Client update(UpdateClientCommand command) {
        if (command.razonSocial() == null) {
            return applyTo(command.id(), cliente -> cliente.update(null, command.idPais()));
        }

        // Las siglas se recalculan al cambiar la razon social, y nadie las escribe (2026-12-09, decidido
        // por el usuario). El candado va antes de mirar cuales estan libres, como en el alta.
        clientPersistencePort.lockAcronymAllocation();

        return applyTo(command.id(), cliente -> {
            String antes = cliente.getRazonSocial();
            cliente.update(command.razonSocial(), command.idPais());

            if (cliente.getRazonSocial().equals(antes)) {
                // Solo cambio el pais, o nada: las siglas se quedan aunque no salgan de la razon
                // social, como las corregidas a mano antes de esta regla.
                return;
            }

            String base = ClientAcronym.base(cliente.getRazonSocial());
            // Si la razon social nueva da la misma base, se quedan las que tiene, con su numero:
            // corregir una tilde no pasa a un cliente de CDN2 a CDN.
            if (!ClientAcronym.vieneDe(cliente.getSigla(), base)) {
                cliente.changeAcronym(siglaLibre(base));
            }
        });
    }

    @Override
    @Transactional
    public void deactivate(DeactivateClientCommand command) {
        applyTo(command.id(), Client::deactivate);
    }

    @Override
    @Transactional
    public Client addEmail(AddClientEmailCommand command) {
        return applyToContacts(command.idCliente(), cliente -> cliente.addEmail(command.correo()));
    }

    @Override
    @Transactional
    public Client removeEmail(RemoveClientEmailCommand command) {
        return applyToContacts(command.idCliente(), cliente -> cliente.removeEmail(command.idCorreo()));
    }

    @Override
    @Transactional
    public Client addPhone(AddClientPhoneCommand command) {
        return applyToContacts(command.idCliente(), cliente -> cliente.addPhone(command.telefono()));
    }

    @Override
    @Transactional
    public Client removePhone(RemoveClientPhoneCommand command) {
        return applyToContacts(command.idCliente(), cliente -> cliente.removePhone(command.idTelefono()));
    }

    @Override
    @Transactional
    public Client chooseDocumentContacts(ChooseDocumentContactsCommand command) {
        return applyToContacts(command.idCliente(),
                cliente -> cliente.chooseDocumentContacts(command.idsTelefonos(), command.idsCorreos()));
    }

    /**
     * Solo una persona {@code SUPERVISOR} supervisa (V53): un ingeniero nombrado supervisor podría
     * aprobar el trabajo que él mismo hizo, y un administrador quedaría con su alcance acotado a un
     * cliente sin que nadie lo decidiera.
     */
    @Override
    @Transactional
    public Client appointSupervisor(AppointSupervisorCommand command) {
        requireSupervisor(command.idPersona());

        return applyTo(command.idCliente(),
                cliente -> cliente.appointSupervisor(command.idPersona(), command.cargo()));
    }

    @Override
    @Transactional
    public Client changeSupervisorTitle(AppointSupervisorCommand command) {
        return applyTo(command.idCliente(),
                cliente -> cliente.changeSupervisorTitle(command.idPersona(), command.cargo()));
    }

    @Override
    @Transactional
    public Client removeSupervisor(RemoveSupervisorCommand command) {
        return applyTo(command.idCliente(), cliente -> cliente.removeSupervisor(command.idPersona()));
    }

    /** Falla con "no existe esa persona" y no con un conflicto de integridad del motor. */
    private void requireSupervisor(UUID idPersona) {
        PersonCommunicationResponse persona = personCommunicationPort.findById(idPersona);
        if (persona.tipoPersona() != PersonType.SUPERVISOR) {
            throw new SupervisorPersonTypeException(idPersona, persona.tipoPersona());
        }
    }

    /**
     * Recupera el cliente, le aplica el cambio, lo guarda y publica lo que haya registrado.
     *
     * <p>Sin restricción de alcance, y aquí vale para todas las escrituras de este módulo: el
     * filtrado por dueño acota lo que se <b>lee</b>, y ningún grupo del realm que llegue aquí
     * tiene autoridad de escritura sobre un cliente. Quien no puede escribir no llega.
     */
    private Client applyTo(UUID id, Consumer<Client> cambio) {
        Client cliente = findById(id, ReadScope.unrestricted());
        cambio.accept(cliente);

        return persistAndPublish(cliente);
    }

    /**
     * Como {@link #applyTo}, pero con la fila del cliente bloqueada hasta guardar (V76): las escrituras de sus
     * contactos se ponen en fila, y cada una lee lo que dejó la anterior. Ver
     * {@link ClientPersistencePort#findByIdForUpdate}.
     */
    private Client applyToContacts(UUID id, Consumer<Client> cambio) {
        Client cliente = clientPersistencePort.findByIdForUpdate(id).orElseThrow(() -> new ClientNotFoundException(id));
        cambio.accept(cliente);

        return persistAndPublish(cliente);
    }

    /**
     * Se publica lo del agregado recibido y no lo del devuelto por el almacén: recoger vacía la
     * lista, y el adaptador reconstruye una instancia distinta que ya no la lleva.
     */
    private Client persistAndPublish(Client cliente) {
        Client guardado = clientPersistencePort.save(cliente);
        eventDispatcherPort.dispatchAll(cliente.pullEvents());

        return guardado;
    }
}

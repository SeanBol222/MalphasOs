package com.malphasos.malphasos.client.application.services.client;

import com.malphasos.malphasos.client.application.ports.input.ClientDocumentContactsPort;
import com.malphasos.malphasos.client.application.ports.output.ClientPersistencePort;
import com.malphasos.malphasos.client.domain.client.EmailClient;
import com.malphasos.malphasos.client.domain.client.PhoneClient;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dice qué contactos de un cliente salen hoy en sus documentos (V76).
 *
 * <p>No comprueba el alcance de quien pregunta, como {@link ClientSupervisorService}: lo llama el informe
 * <b>después</b> de haber comprobado que quien lo pide tiene derecho a él, y a esa altura el cliente ya es suyo.
 */
@Service
@RequiredArgsConstructor
public class ClientDocumentContactsService implements ClientDocumentContactsPort {

    private final ClientPersistencePort clientPersistencePort;

    @Override
    @Transactional(readOnly = true)
    public Optional<DocumentContactsOf> contactsOf(UUID idCliente) {
        return clientPersistencePort.findById(idCliente)
                .map(cliente -> new DocumentContactsOf(
                        cliente.documentPhones().stream().map(PhoneClient::getTelefono).toList(),
                        cliente.documentEmails().stream().map(EmailClient::getCorreo).toList()));
    }
}

package com.malphasos.malphasos.client.infrastructure.output.mapper;

import com.malphasos.malphasos.client.domain.client.Client;
import com.malphasos.malphasos.client.domain.client.ClientSupervisor;
import com.malphasos.malphasos.client.domain.client.EmailClient;
import com.malphasos.malphasos.client.domain.client.IdentificationType;
import com.malphasos.malphasos.client.domain.client.PhoneClient;
import com.malphasos.malphasos.client.infrastructure.output.entities.ClientEntity;
import com.malphasos.malphasos.client.infrastructure.output.entities.ClientSupervisorEntity;
import com.malphasos.malphasos.client.infrastructure.output.entities.EmailClientEntity;
import com.malphasos.malphasos.client.infrastructure.output.entities.PhoneClientEntity;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Traduce entre el agregado y sus filas.
 *
 * <p>A mano, no con MapStruct: el agregado se construye por {@code rehydrate} y no ofrece setters ni
 * builder a propósito. Aquí además hay reglas que ningún generador podría adivinar —qué hacer con
 * un representante retirado, cómo casar filas existentes con el estado del agregado—, y por eso el
 * mapeo hacia la entidad recibe la fila actual en vez de construir una nueva.
 */
@Component
public class ClientPersistenceMapper {

    public Client toDomain(ClientEntity entity) {
        List<EmailClient> correos = entity.getCorreos().stream()
                .map(correo -> EmailClient.rehydrate(
                        correo.getId(), correo.getCorreo(), correo.getOrden(), correo.isEstadoActivo(),
                        correo.isEnDocumentos()))
                .toList();

        List<PhoneClient> telefonos = entity.getTelefonos().stream()
                .map(telefono -> PhoneClient.rehydrate(
                        telefono.getId(), telefono.getTelefono(), telefono.getOrden(), telefono.isEstadoActivo(),
                        telefono.isEnDocumentos()))
                .toList();

        // Solo los supervisores activos: el agregado responde "quien supervisa hoy a este cliente",
        // y los retirados quedan en la tabla como historial.
        List<ClientSupervisor> supervisores = entity.getSupervisores().stream()
                .filter(ClientSupervisorEntity::isEstadoActivo)
                .map(fila -> new ClientSupervisor(fila.getPersona(), fila.getCargo()))
                .toList();

        return Client.rehydrate(
                entity.getId(),
                entity.getDocumento(),
                IdentificationType.desdeEsquema(entity.getTipoIdentificacion()),
                entity.getRazonSocial(),
                entity.getSigla(),
                entity.getIdPais(),
                entity.isEstadoActivo(),
                correos,
                telefonos,
                supervisores);
    }

    public List<Client> toDomainList(List<ClientEntity> entities) {
        return entities.stream().map(this::toDomain).toList();
    }

    /**
     * Vuelca el agregado sobre su fila.
     *
     * <p>Recibe la entidad existente cuando la hay, para conservar las filas hijas que JPA ya
     * gestiona y limitarse a poner al día su contenido. Construir una entidad nueva en cada guardado
     * haría que Hibernate insertara duplicados de los contactos.
     */
    public ClientEntity toEntity(Client cliente, ClientEntity existente) {
        ClientEntity entity = existente != null ? existente : new ClientEntity();

        entity.setId(cliente.getId());
        entity.setDocumento(cliente.getDocumento());
        entity.setTipoIdentificacion(cliente.getTipoIdentificacion().valorEnEsquema());
        entity.setRazonSocial(cliente.getRazonSocial());
        entity.setSigla(cliente.getSigla());
        entity.setIdPais(cliente.getIdPais());
        entity.setEstadoActivo(cliente.isEstadoActivo());

        sincronizarCorreos(cliente, entity);
        sincronizarTelefonos(cliente, entity);
        sincronizarSupervisores(cliente, entity);

        return entity;
    }

    private void sincronizarCorreos(Client cliente, ClientEntity entity) {
        for (EmailClient correo : cliente.getCorreos()) {
            EmailClientEntity fila = entity.getCorreos().stream()
                    .filter(existente -> existente.getId().equals(correo.getId()))
                    .findFirst()
                    .orElseGet(() -> {
                        EmailClientEntity nueva = new EmailClientEntity();
                        nueva.setId(correo.getId());
                        nueva.setCorreo(correo.getCorreo());
                        // La posición no cambia una vez puesta (V72): solo se escribe al insertar.
                        nueva.setOrden(correo.getOrden());
                        nueva.setCliente(entity);
                        entity.getCorreos().add(nueva);

                        return nueva;
                    });

            fila.setEstadoActivo(correo.isEstadoActivo());
            fila.setEnDocumentos(correo.isEnDocumentos());
        }
    }

    private void sincronizarTelefonos(Client cliente, ClientEntity entity) {
        for (PhoneClient telefono : cliente.getTelefonos()) {
            PhoneClientEntity fila = entity.getTelefonos().stream()
                    .filter(existente -> existente.getId().equals(telefono.getId()))
                    .findFirst()
                    .orElseGet(() -> {
                        PhoneClientEntity nueva = new PhoneClientEntity();
                        nueva.setId(telefono.getId());
                        nueva.setTelefono(telefono.getTelefono());
                        // La posición no cambia una vez puesta (V76): solo se escribe al insertar.
                        nueva.setOrden(telefono.getOrden());
                        nueva.setCliente(entity);
                        entity.getTelefonos().add(nueva);

                        return nueva;
                    });

            fila.setEstadoActivo(telefono.isEstadoActivo());
            fila.setEnDocumentos(telefono.isEnDocumentos());
        }
    }

    /**
     * Los supervisores son el único caso donde la fila puede tener que cambiar de estado sin que el
     * agregado lo diga: quien ya no está es que fue retirado, y su fila queda inactiva en vez de
     * desaparecer. Quien vuelve a estarlo reactiva la suya, con el cargo de ahora.
     */
    private void sincronizarSupervisores(Client cliente, ClientEntity entity) {
        Map<UUID, ClientSupervisor> activos = cliente.getSupervisores().stream()
                .collect(Collectors.toMap(ClientSupervisor::idPersona, Function.identity()));

        for (ClientSupervisorEntity fila : entity.getSupervisores()) {
            ClientSupervisor supervisor = activos.get(fila.getPersona());
            fila.setEstadoActivo(supervisor != null);
            if (supervisor != null) {
                fila.setCargo(supervisor.cargo());
            }
        }

        for (ClientSupervisor supervisor : activos.values()) {
            boolean yaEsta = entity.getSupervisores().stream()
                    .anyMatch(fila -> fila.getPersona().equals(supervisor.idPersona()));

            if (!yaEsta) {
                ClientSupervisorEntity nueva = new ClientSupervisorEntity();
                nueva.setPersona(supervisor.idPersona());
                nueva.setCliente(entity);
                nueva.setCargo(supervisor.cargo());
                nueva.setEstadoActivo(true);
                entity.getSupervisores().add(nueva);
            }
        }
    }
}

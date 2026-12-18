package com.malphasos.malphasos.client.domain.client;

import com.malphasos.malphasos.client.domain.client.events.ClientCreatedEvent;
import com.malphasos.malphasos.client.domain.client.events.ClientDeactivatedEvent;
import com.malphasos.malphasos.client.domain.client.events.ClientPayload;
import com.malphasos.malphasos.client.domain.client.events.ClientUpdatedEvent;
import com.malphasos.malphasos.client.domain.client.events.SupervisorAppointedEvent;
import com.malphasos.malphasos.client.domain.client.events.SupervisorPayload;
import com.malphasos.malphasos.client.domain.client.events.SupervisorRemovedEvent;
import com.malphasos.malphasos.shared.domain.events.AggregateRoot;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * Organización que contrata el mantenimiento de sus equipos.
 *
 * <p>El agregado abarca al cliente, sus correos y teléfonos —que no existen sin él— y los
 * personas que lo supervisan. <b>No abarca sus sedes</b>: cada
 * sede es un agregado propio que apunta aquí por identificador, de modo que cargar un cliente no
 * arrastra su organización entera y dos personas editando sedes distintas no compiten por la misma
 * fila.
 *
 * <p>Los supervisores se guardan como identificadores de persona y no como objetos: pertenecen a
 * otro contexto acotado, y traérselos aquí ataría este módulo al modelo de personas. Hasta V53 eran los
 * representantes legales, que solo daban cuenta al cliente; ver {@link ClientSupervisor}.
 */
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Client extends AggregateRoot {

    @EqualsAndHashCode.Include
    private final UUID id;

    /** NIT o documento. No cambia: es como se identifica al cliente frente al Estado. */
    private final String documento;

    private final IdentificationType tipoIdentificacion;

    private String razonSocial;

    /**
     * Encabeza el número de las hojas de vida: «HV-CDN-7A3E91» desde {@code V68}. Desde {@code V19}. Se genera de la razón
     * social al crear el cliente y, desde el 2026-12-09, se recalcula cuando la razón social cambia;
     * ver {@link ClientAcronym}.
     */
    private String sigla;

    /** Puede faltar: el esquema lo admite nulo. */
    private UUID idPais;

    private boolean estadoActivo;

    /**
     * Todos, también los retirados, ordenados por su posición (V72): en el orden de registro; los anteriores a
     * V72, en el orden en que los imprimía su último informe.
     */
    private final List<EmailClient> correos;

    /** Todos, también los retirados, ordenados por su posición (V76): en el orden de registro. */
    private final List<PhoneClient> telefonos;

    /** Quienes lo supervisan hoy, por persona, en el orden en que se nombraron. */
    private final Map<UUID, ClientSupervisor> supervisores;

    private Client(
            UUID id,
            String documento,
            IdentificationType tipoIdentificacion,
            String razonSocial,
            String sigla,
            UUID idPais,
            boolean estadoActivo,
            List<EmailClient> correos,
            List<PhoneClient> telefonos,
            List<ClientSupervisor> supervisores) {

        this.id = id;
        this.documento = documento;
        this.tipoIdentificacion = tipoIdentificacion;
        this.razonSocial = razonSocial;
        this.sigla = sigla;
        this.idPais = idPais;
        this.estadoActivo = estadoActivo;
        // Copias propias: el agregado no comparte sus colecciones con quien lo construyo. En el
        // original las listas ni siquiera se inicializaban, de modo que agregar el primer correo
        // lanzaba NullPointerException.
        this.correos = new ArrayList<>(correos);
        // Por su posición y no por como llegaron: la base no promete el orden de las filas, y la entidad no
        // lleva @OrderBy para que el orden no dependa de la persistencia (V72).
        this.correos.sort(Comparator.comparingInt(EmailClient::getOrden));
        this.telefonos = new ArrayList<>(telefonos);
        this.telefonos.sort(Comparator.comparingInt(PhoneClient::getOrden));
        this.supervisores = new LinkedHashMap<>();
        supervisores.forEach(supervisor -> this.supervisores.put(supervisor.idPersona(), supervisor));
    }

    /**
     * Registra un cliente nuevo, con la sigla que le corresponde a su razón social.
     *
     * <p>Sin mirar si otro cliente ya la tiene: el desempate es del servicio, que sabe qué siglas
     * existen. Este camino queda para quien no necesita desempatar —las pruebas, sobre todo—.
     */
    public static Client create(
            String documento, IdentificationType tipoIdentificacion, String razonSocial, UUID idPais) {

        return create(documento, tipoIdentificacion, razonSocial, idPais,
                ClientAcronym.base(validarRazonSocial(razonSocial)));
    }

    /** Registra un cliente nuevo con la sigla ya desempatada. */
    public static Client create(
            String documento,
            IdentificationType tipoIdentificacion,
            String razonSocial,
            UUID idPais,
            String sigla) {

        Client cliente = new Client(
                UUID.randomUUID(),
                validarDocumento(documento),
                exigirTipo(tipoIdentificacion),
                validarRazonSocial(razonSocial),
                ClientAcronym.validar(sigla),
                idPais,
                true,
                List.of(),
                List.of(),
                List.of());

        cliente.registerEvent(new ClientCreatedEvent(
                cliente.metadataFor(ClientCreatedEvent.TYPE), cliente.payload()));

        return cliente;
    }

    /** Reconstruye un cliente ya existente desde lo persistido, sin registrar eventos. */
    public static Client rehydrate(
            UUID id,
            String documento,
            IdentificationType tipoIdentificacion,
            String razonSocial,
            String sigla,
            UUID idPais,
            boolean estadoActivo,
            List<EmailClient> correos,
            List<PhoneClient> telefonos,
            List<ClientSupervisor> supervisores) {

        return new Client(
                id, documento, tipoIdentificacion, razonSocial, sigla, idPais, estadoActivo,
                correos, telefonos, supervisores);
    }

    /** Cambia la razón social o el país. Un valor nulo deja el campo como está. */
    public void update(String razonSocial, UUID idPais) {
        boolean cambio = false;

        if (razonSocial != null) {
            String validada = validarRazonSocial(razonSocial);
            if (!validada.equals(this.razonSocial)) {
                this.razonSocial = validada;
                cambio = true;
            }
        }
        if (idPais != null && !idPais.equals(this.idPais)) {
            this.idPais = idPais;
            cambio = true;
        }

        if (cambio) {
            registerEvent(new ClientUpdatedEvent(metadataFor(ClientUpdatedEvent.TYPE), payload()));
        }
    }

    /**
     * Pone las siglas recalculadas. No hace nada si son las que ya tenía.
     *
     * <p>Desde el 2026-12-09 nadie las escribe: el servicio las recalcula al cambiar la razón social y
     * comprueba que no las tenga otro cliente. Las hojas de vida ya numeradas
     * conservan su número con la sigla vieja: decidido por el usuario el 2026-10-05, para que ningún
     * papel impreso deje de coincidir con el sistema.
     */
    public void changeAcronym(String sigla) {
        String nueva = ClientAcronym.validar(sigla);

        if (nueva.equals(this.sigla)) {
            // Un cambio que no cambia nada no emite evento.
            return;
        }

        this.sigla = nueva;
        registerEvent(new ClientUpdatedEvent(metadataFor(ClientUpdatedEvent.TYPE), payload()));
    }

    /** Retira el cliente sin borrarlo. Retirar dos veces no emite dos eventos. */
    public void deactivate() {
        if (!estadoActivo) {
            return;
        }

        this.estadoActivo = false;
        registerEvent(new ClientDeactivatedEvent(
                metadataFor(ClientDeactivatedEvent.TYPE), payload()));
    }

    // ---------------------------------------------------------------------------
    // Supervisores
    // ---------------------------------------------------------------------------

    /**
     * Nombra supervisora a una persona, o le cambia el cargo si ya lo era.
     *
     * <p>Nombrar a quien ya lo es con el mismo cargo no hace nada. La relación es de muchos a muchos
     * —una persona puede supervisar a varios clientes—, y que la persona sea de las que supervisan lo
     * comprueba el servicio, que es quien puede preguntarle al módulo de personas.
     */
    public void appointSupervisor(UUID idPersona, String cargo) {
        ClientSupervisor nuevo = new ClientSupervisor(idPersona, cargo);
        if (nuevo.equals(supervisores.get(idPersona))) {
            return;
        }

        supervisores.put(idPersona, nuevo);
        registerEvent(new SupervisorAppointedEvent(
                metadataFor(SupervisorAppointedEvent.TYPE), new SupervisorPayload(idPersona, nuevo.cargo())));
    }

    /** Cambia el cargo de quien ya supervisa al cliente. Falla si no lo supervisa. */
    public void changeSupervisorTitle(UUID idPersona, String cargo) {
        if (!supervisores.containsKey(idPersona)) {
            throw new IllegalArgumentException(
                    "La persona " + idPersona + " no supervisa a este cliente");
        }

        appointSupervisor(idPersona, cargo);
    }

    /** Retira a una persona de la supervisión. Retirar a quien no lo es no hace nada. */
    public void removeSupervisor(UUID idPersona) {
        if (supervisores.remove(idPersona) == null) {
            return;
        }

        registerEvent(new SupervisorRemovedEvent(
                metadataFor(SupervisorRemovedEvent.TYPE), new SupervisorPayload(idPersona, null)));
    }

    // ---------------------------------------------------------------------------
    // Correos y telefonos
    // ---------------------------------------------------------------------------

    /**
     * Agrega un correo de contacto.
     *
     * <p>No emite evento: es contabilidad interna del cliente y no hay nadie fuera a quien le
     * importe. Los eventos describen hechos que otro contexto podría querer saber.
     *
     * <p>Queda de último (V72): su posición es la mayor del cliente más uno, <b>contando los retirados</b>.
     * Una posición no se reutiliza, de modo que volver a registrar un correo retirado no lo cuela delante de
     * otro más antiguo. Dos altas a la vez sobre el mismo cliente calculan la misma posición y la segunda
     * choca con {@code UQ_correo_cliente_orden}: un conflicto, como cualquier otra escritura concurrente.
     */
    public EmailClient addEmail(String correo) {
        int siguiente = correos.stream().mapToInt(EmailClient::getOrden).max().orElse(0) + 1;
        EmailClient nuevo = EmailClient.create(correo, siguiente);
        correos.add(nuevo);

        return nuevo;
    }

    /**
     * Retira un correo, dejándolo inactivo.
     *
     * <p>Falla si no existe. El original lo buscaba y, si no lo encontraba, no hacía nada y
     * devolvía como si hubiera funcionado. Si estaba escogido para los documentos deja de estarlo (V76), y si no
     * queda ningún correo escogido vuelven a salir los dos primeros.
     */
    public void removeEmail(UUID idCorreo) {
        correos.stream()
                .filter(correo -> correo.getId().equals(idCorreo))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "El cliente no tiene un correo con el identificador " + idCorreo))
                .deactivate();
    }

    /**
     * Agrega un teléfono de contacto, sin evento, como un correo.
     *
     * <p>Queda de último (V76), con la misma regla que {@link #addEmail}: su posición es la mayor del cliente más
     * uno, contando los retirados, y no se reutiliza. Dos altas a la vez chocan con {@code UQ_telefono_cliente_orden}.
     */
    public PhoneClient addPhone(String telefono) {
        int siguiente = telefonos.stream().mapToInt(PhoneClient::getOrden).max().orElse(0) + 1;
        PhoneClient nuevo = PhoneClient.create(telefono, siguiente);
        telefonos.add(nuevo);

        return nuevo;
    }

    /** Retira un teléfono, dejándolo inactivo. Falla si no existe. Como un correo, pierde su marca (V76). */
    public void removePhone(UUID idTelefono) {
        telefonos.stream()
                .filter(telefono -> telefono.getId().equals(idTelefono))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "El cliente no tiene un telefono con el identificador " + idTelefono))
                .deactivate();
    }

    /**
     * Escoge qué teléfonos y qué correos salen en sus documentos (V76, decidido por el usuario el 2026-12-17).
     *
     * <p>Reemplaza la elección entera: quedan escogidos los nombrados y dejan de estarlo los demás. Una lista vacía
     * significa «nadie escoge» para esa clase de contacto, y vuelven a salir los dos primeros. Cada lista lleva como
     * mucho {@link DocumentContacts#MAXIMO}, sin repetidos, y solo contactos vigentes de este cliente. Se comprueban
     * las dos antes de tocar nada: o cambia todo lo pedido o nada.
     *
     * <p>No emite evento, como añadir o retirar un contacto: es contabilidad interna del cliente, y quien imprime
     * lee la elección cuando imprime. Escoger lo que ya estaba escogido no cambia nada.
     */
    public void chooseDocumentContacts(List<UUID> idsTelefonos, List<UUID> idsCorreos) {
        Set<UUID> telefonosEscogidos = validarEleccion(idsTelefonos, telefonos, PhoneClient::getId,
                PhoneClient::isEstadoActivo, "telefono");
        Set<UUID> correosEscogidos = validarEleccion(idsCorreos, correos, EmailClient::getId,
                EmailClient::isEstadoActivo, "correo");

        telefonos.forEach(telefono -> telefono.markForDocuments(telefonosEscogidos.contains(telefono.getId())));
        correos.forEach(correo -> correo.markForDocuments(correosEscogidos.contains(correo.getId())));
    }

    private static <T> Set<UUID> validarEleccion(
            List<UUID> ids, Collection<T> contactos, Function<T, UUID> idDe, Predicate<T> vigente,
            String clase) {

        if (ids == null) {
            throw new IllegalArgumentException(
                    "Hay que decir que " + clase + "s salen en los documentos; una lista vacia es que nadie escoge");
        }
        if (ids.size() > DocumentContacts.MAXIMO) {
            throw new IllegalArgumentException("En los documentos salen como mucho " + DocumentContacts.MAXIMO + " "
                    + clase + "s, y se escogieron " + ids.size());
        }

        Set<UUID> escogidos = new HashSet<>();
        for (UUID id : ids) {
            if (id == null || !escogidos.add(id)) {
                throw new IllegalArgumentException("Un " + clase + " no se escoge dos veces ni sin identificador: " + id);
            }
            T contacto = contactos.stream()
                    .filter(candidato -> idDe.apply(candidato).equals(id))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "El cliente no tiene un " + clase + " con el identificador " + id));
            if (!vigente.test(contacto)) {
                throw new IllegalArgumentException(
                        "Un " + clase + " retirado no sale en los documentos: " + id);
            }
        }

        return escogidos;
    }

    /**
     * Los correos que salen en sus documentos —informes y hojas de vida— (V76): los escogidos, y si no hay ninguno
     * escogido, los dos primeros vigentes por su posición (V72): si se retira uno, sube el siguiente. Ver
     * {@link DocumentContacts}.
     */
    public List<EmailClient> documentEmails() {
        return DocumentContacts.paraDocumentos(
                correos.stream().filter(EmailClient::isEstadoActivo).toList(), EmailClient::isEnDocumentos);
    }

    /** Los teléfonos que salen en sus documentos, con la misma regla que {@link #documentEmails()} (V76). */
    public List<PhoneClient> documentPhones() {
        return DocumentContacts.paraDocumentos(
                telefonos.stream().filter(PhoneClient::isEstadoActivo).toList(), PhoneClient::isEnDocumentos);
    }

    /** Los correos y teléfonos se entregan sin posibilidad de alterarlos desde fuera. */
    public List<EmailClient> getCorreos() {
        return List.copyOf(correos);
    }

    public List<PhoneClient> getTelefonos() {
        return List.copyOf(telefonos);
    }

    public List<ClientSupervisor> getSupervisores() {
        return List.copyOf(supervisores.values());
    }

    @Override
    protected String aggregateType() {
        return "Client";
    }

    @Override
    protected String aggregateId() {
        return id.toString();
    }

    private ClientPayload payload() {
        return new ClientPayload(documento, razonSocial);
    }

    private static String validarDocumento(String documento) {
        if (documento == null || documento.isBlank()) {
            throw new IllegalArgumentException("Un cliente necesita su documento");
        }

        String limpio = documento.trim();
        if (limpio.length() > 11) {
            throw new IllegalArgumentException(
                    "El documento no puede pasar de 11 caracteres, y se recibio: " + limpio);
        }

        return limpio;
    }

    private static IdentificationType exigirTipo(IdentificationType tipo) {
        if (tipo == null) {
            throw new IllegalArgumentException("Un cliente necesita su tipo de identificacion");
        }

        return tipo;
    }

    private static String validarRazonSocial(String razonSocial) {
        if (razonSocial == null || razonSocial.isBlank()) {
            throw new IllegalArgumentException("Un cliente necesita razon social");
        }

        return razonSocial.trim();
    }
}

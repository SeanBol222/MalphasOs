package com.malphasos.malphasos.equipment.application.services.clientEquipment;

import com.malphasos.malphasos.client.application.ports.input.ServiceAreaServicePort;
import com.malphasos.malphasos.client.application.ports.input.ClientOwnershipPort;
import com.malphasos.malphasos.client.domain.serviceArea.ServiceArea;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ModelServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.ClientEquipmentPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.WorkOrderAttendancePort;
import com.malphasos.malphasos.equipment.application.ports.output.ClientEquipmentReportsPort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentPhotoPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.ExternalInterventionPersistencePort;
import com.malphasos.malphasos.equipment.application.model.clientEquipment.ClientEquipmentUsage;
import com.malphasos.malphasos.equipment.application.model.clientEquipment.RelocationOutcome;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.CorrectClientEquipmentCommand;
import com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentInUseException;
import com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentSerialTakenException;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.DecommissionClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RegisterClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RelocateClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RelocateManyClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.UpdateClientEquipmentCommand;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CrossClientRelocationException;
import com.malphasos.malphasos.equipment.domain.exception.RelocationDuringWorkOrderException;
import com.malphasos.malphasos.equipment.domain.model.Model;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Collection;
import java.util.Set;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orquesta el inventario de equipos de los clientes.
 *
 * <p>Es el punto donde el catálogo se encuentra con la organización del cliente, y el primer sitio
 * donde este módulo <b>consulta a {@code client}</b>: hasta ahora era `client` quien consultaba a
 * los demás. No hay ciclo, porque `client` no conoce a `equipment`.
 *
 * <p>Dos reglas que ninguna clave foránea puede imponer, porque comprueban que la fila exista y no
 * que esté activa: no se incorpora una unidad de un modelo retirado, ni se instala o traslada a un
 * área de servicio cerrada.
 *
 * <p>Y una tercera que ningún {@code CHECK} podría expresar sin cruzar tres tablas: una unidad solo
 * se traslada a áreas de su propio cliente. En el alta no hay nada equivalente que comprobar,
 * porque es el área elegida la que define de qué cliente pasa a ser la unidad.
 */
@Service
@RequiredArgsConstructor
public class ClientEquipmentService implements ClientEquipmentServicePort {

    private final ClientEquipmentPersistencePort clientEquipmentPersistencePort;
    private final ModelServicePort modelServicePort;
    private final ServiceAreaServicePort serviceAreaServicePort;

    /**
     * El camino del equipo a su dueño lo recorre el módulo de clientes, no este.
     *
     * <p>Un equipo guarda su área; de ahí al cliente hay dos saltos más que son suyos. Preguntarle
     * evita que este módulo una tres tablas ajenas en una consulta propia, que es la clase de atajo
     * que convierte dos módulos en uno.
     */
    private final ClientOwnershipPort clientOwnershipPort;
    private final EventDispatcherPort eventDispatcherPort;
    private final WorkOrderAttendancePort workOrderAttendancePort;
    private final ClientEquipmentReportsPort clientEquipmentReportsPort;
    private final ExternalInterventionPersistencePort externalInterventionPersistencePort;
    private final EquipmentPhotoPersistencePort equipmentPhotoPersistencePort;

    @Override
    @Transactional(readOnly = true)
    public List<ClientEquipment> findAll(ReadScope alcance) {
        if (alcance.coversEverything()) {
            return clientEquipmentPersistencePort.findAll();
        }

        Set<UUID> areas = clientOwnershipPort.serviceAreasOf(alcance.visibleClients());

        // Sin áreas no hay equipos, y preguntarlo igual sería un «IN ()» que algunos motores ni
        // aceptan. Un representante recién nombrado sobre un cliente sin sedes cae aquí.
        if (areas.isEmpty()) {
            return List.of();
        }

        return clientEquipmentPersistencePort.findByServiceAreaIn(areas);
    }

    @Override
    @Transactional(readOnly = true)
    public ClientEquipment findById(UUID id, ReadScope alcance) {
        ClientEquipment unidad = clientEquipmentPersistencePort.findById(id)
                .orElseThrow(() -> new ClientEquipmentNotFoundException(id));

        // El dueño está a tres saltos —equipo, área, sede, cliente— y el módulo de clientes lo
        // resuelve en una sola llamada con findOwningClient, que ya existía para la regla del
        // traslado. Solo se pregunta cuando el alcance restringe.
        if (!alcance.coversEverything()
                && !alcance.covers(serviceAreaServicePort.findOwningClient(unidad.getIdAreaServicio()))) {
            throw new ClientEquipmentNotFoundException(id);
        }

        return unidad;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, UUID> equipmentTypesOf(Collection<UUID> idsEquipos) {
        return clientEquipmentPersistencePort.findEquipmentTypes(idsEquipos);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientEquipment> findByServiceArea(UUID idAreaServicio, ReadScope alcance) {
        // Esta es la única de las tres que no necesita comprobar nada: resolver el área con el
        // alcance ya lanza «esa área no existe» si es de otro cliente. La comprobación de existencia
        // y la de pertenencia son la misma llamada.
        serviceAreaServicePort.findById(idAreaServicio, alcance);

        return clientEquipmentPersistencePort.findByServiceArea(idAreaServicio);
    }

    @Override
    @Transactional
    public ClientEquipment register(RegisterClientEquipmentCommand command) {
        Model modelo = modelServicePort.findById(command.idModelo());
        if (!modelo.isEstadoActivo()) {
            throw new IllegalArgumentException(
                    "No se puede incorporar una unidad de un modelo retirado: " + modelo.getId());
        }

        requireActiveServiceArea(command.idAreaServicio());

        return persistAndPublish(conCodigoLibre(() -> ClientEquipment.register(
                command.serie(),
                command.idModelo(),
                command.idAreaServicio(),
                command.numeroInventario(),
                command.fechaCompra(),
                command.valorCompra(),
                command.proveedor())));
    }

    static final int INTENTOS_DE_CODIGO = 10;

    /**
     * Registra la unidad con un identificador cuyo código interno —su prefijo— no tenga ya otra (V64).
     *
     * <p>Como el número de reportes y órdenes: un código impreso en una hoja de vida entregada no puede
     * alargarse después, así que se elige otro identificador. Las descartadas no emiten nada, porque no se
     * guardan.
     */
    private ClientEquipment conCodigoLibre(java.util.function.Supplier<ClientEquipment> nueva) {
        for (int intento = 0; intento < INTENTOS_DE_CODIGO; intento++) {
            ClientEquipment unidad = nueva.get();

            if (!clientEquipmentPersistencePort.codeTaken(unidad.getCodigoInterno())) {
                return unidad;
            }
        }

        throw new IllegalStateException("No se encontro un codigo interno libre en "
                + INTENTOS_DE_CODIGO + " intentos");
    }

    @Override
    @Transactional
    public ClientEquipment relocate(RelocateClientEquipmentCommand command) {
        requireActiveServiceArea(command.idAreaServicio());

        // La unidad se busca sin restriccion: el alcance acota lecturas, y trasladar exige
        // equipment.assign, que solo tienen los ingenieros y los administradores.
        ClientEquipment unidad = findById(command.id(), ReadScope.unrestricted());
        moveTo(unidad, command.idAreaServicio(), serviceAreaServicePort::findOwningClient);

        return persistAndPublish(unidad);
    }

    /** El tope de un traslado por lote: una sola petición no mueve más equipos que estos. */
    static final int TRASLADO_MAXIMO = 500;

    /**
     * Traslada varios equipos a la misma área, equipo por equipo (2026-12-18, «Pasar equipos a otra área»).
     *
     * <p>El lote entero falla solo por lo que es del lote: el área de destino —que no exista, o que esté
     * cerrada, comprobado primero, como en el traslado de uno— y la lista —vacía, con más de
     * {@value #TRASLADO_MAXIMO}, con un nulo o con un repetido—. Cada equipo pasa por las mismas reglas del
     * traslado de uno ({@link #moveTo}) y uno rechazado no impide trasladar a los demás: no existe, es de otro
     * cliente, o está en una orden sin ejecutar. Uno que ya estaba en el área de destino cuenta como trasladado
     * y no publica nada, porque no se movió.
     *
     * <p>Una sola transacción para todos los que pasan, y cada uno publica su evento después de guardarse, como
     * el de uno. Los rechazos se deciden aquí dentro, sin cruzar ningún proxy transaccional, de modo que no
     * marcan la transacción para deshacerse. El cliente de cada área se pregunta una vez por lote.
     */
    @Override
    @Transactional
    public RelocationOutcome relocateMany(RelocateManyClientEquipmentCommand command) {
        UUID destino = command.idAreaServicio();
        requireActiveServiceArea(destino);
        List<UUID> ids = requireRelocationList(command.idsEquipos());

        Map<UUID, UUID> clientes = new HashMap<>();
        Function<UUID, UUID> clienteDelArea =
                area -> clientes.computeIfAbsent(area, serviceAreaServicePort::findOwningClient);

        List<UUID> trasladados = new ArrayList<>();
        List<RelocationOutcome.Rejection> rechazados = new ArrayList<>();
        for (UUID id : ids) {
            RelocationOutcome.Reason motivo = relocateOne(id, destino, clienteDelArea);
            if (motivo == null) {
                trasladados.add(id);
            } else {
                rechazados.add(new RelocationOutcome.Rejection(id, motivo));
            }
        }

        return new RelocationOutcome(trasladados, rechazados);
    }

    /** Traslada un equipo del lote; devuelve por qué no se pudo, o nulo si quedó en el área de destino. */
    private RelocationOutcome.Reason relocateOne(UUID id, UUID destino, Function<UUID, UUID> clienteDelArea) {
        try {
            ClientEquipment unidad = findById(id, ReadScope.unrestricted());
            moveTo(unidad, destino, clienteDelArea);
            persistAndPublish(unidad);

            return null;
        } catch (ClientEquipmentNotFoundException e) {
            return RelocationOutcome.Reason.NOT_FOUND;
        } catch (CrossClientRelocationException e) {
            return RelocationOutcome.Reason.CROSS_CLIENT;
        } catch (RelocationDuringWorkOrderException e) {
            return RelocationOutcome.Reason.IN_UNEXECUTED_WORK_ORDER;
        }
    }

    /** La lista de un traslado por lote: de 1 a {@value #TRASLADO_MAXIMO} identificadores, sin nulos ni repetidos. */
    private static List<UUID> requireRelocationList(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("Hay que nombrar al menos un equipo para trasladar");
        }
        if (ids.size() > TRASLADO_MAXIMO) {
            throw new IllegalArgumentException("No se trasladan mas de " + TRASLADO_MAXIMO
                    + " equipos a la vez: llegaron " + ids.size());
        }
        // Con un recorrido y no con contains(null): las listas inmutables lanzan al preguntarles por un nulo.
        if (ids.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Un identificador de equipo del traslado llego vacio");
        }
        if (new HashSet<>(ids).size() != ids.size()) {
            throw new IllegalArgumentException("Un equipo aparece dos veces en el traslado");
        }

        return ids;
    }

    /**
     * Las reglas de trasladar una unidad, las mismas para una sola y para un lote: que el área de destino sea de
     * su cliente y que la unidad no esté en una orden sin ejecutar. El área de destino abierta se comprueba antes,
     * una vez por operación.
     */
    private void moveTo(ClientEquipment unidad, UUID destino, Function<UUID, UUID> clienteDelArea) {
        requireSameClient(unidad, destino, clienteDelArea);
        requireNotInUnexecutedWorkOrder(unidad, destino);
        unidad.relocateTo(destino);
    }

    /**
     * Una unidad en una orden sin ejecutar no cambia de área (V50): la orden ya no guarda el área de cada
     * equipo, y la lee de la unidad hasta congelarla al ejecutarse. «Trasladarla» al área donde ya está no
     * es trasladarla, y no se rechaza.
     */
    private void requireNotInUnexecutedWorkOrder(ClientEquipment unidad, UUID idAreaDestino) {
        if (!idAreaDestino.equals(unidad.getIdAreaServicio())
                && workOrderAttendancePort.inUnexecutedWorkOrder(unidad.getId())) {
            throw new RelocationDuringWorkOrderException(unidad.getId());
        }
    }

    @Override
    @Transactional
    public ClientEquipment update(UpdateClientEquipmentCommand command) {
        ClientEquipment unidad = findById(command.id(), ReadScope.unrestricted());
        unidad.update(command.numeroInventario(), command.fechaCompra(), command.valorCompra(),
                command.proveedor(), command.serie());

        return persistAndPublish(unidad);
    }

    @Override
    @Transactional(readOnly = true)
    public ClientEquipmentUsage usageOf(UUID id, ReadScope alcance) {
        return usageOf(findById(id, alcance));
    }

    /**
     * Corrige el modelo y la serie mientras nada cite la unidad (2026-12-05, decidido por el usuario).
     *
     * <p>El uso se mira otra vez al guardar, aunque la ventana ya lo preguntó al abrirse: entre una cosa y otra
     * pudieron meterla en una orden o ponerle foto. El modelo nuevo se comprueba como en el alta —que exista y
     * no esté retirado—, y la serie repetida en ese modelo se dice con su código antes de que la rechace el
     * índice.
     */
    @Override
    @Transactional
    public ClientEquipment correct(CorrectClientEquipmentCommand command) {
        ClientEquipment unidad = findById(command.id(), ReadScope.unrestricted());
        if (!usageOf(unidad).corregible()) {
            throw new ClientEquipmentInUseException(unidad.getId());
        }

        Model modelo = modelServicePort.findById(command.idModelo());
        if (!modelo.isEstadoActivo() && !modelo.getId().equals(unidad.getIdModelo())) {
            throw new IllegalArgumentException(
                    "No se puede poner un modelo retirado a una unidad: " + modelo.getId());
        }

        unidad.correct(command.idModelo(), command.serie());
        if (clientEquipmentPersistencePort.serialTaken(unidad.getIdModelo(), unidad.getSerie(), unidad.getId())) {
            throw new ClientEquipmentSerialTakenException(unidad.getSerie());
        }

        return persistAndPublish(unidad);
    }

    private ClientEquipmentUsage usageOf(ClientEquipment unidad) {
        return new ClientEquipmentUsage(
                clientEquipmentReportsPort.reportsOf(unidad.getId()),
                externalInterventionPersistencePort.countByEquipment(unidad.getId()),
                equipmentPhotoPersistencePort.exists(unidad.getId()));
    }

    @Override
    @Transactional
    public void decommission(DecommissionClientEquipmentCommand command) {
        ClientEquipment unidad = findById(command.id(), ReadScope.unrestricted());
        unidad.decommission();

        persistAndPublish(unidad);
    }

    /**
     * Una unidad solo se mueve entre áreas del cliente que la posee.
     *
     * <p>Puede cambiar de área dentro de una sede y también de sede, mientras el cliente sea el
     * mismo. Cruzar a otro cliente dejaría el historial de mantenimiento de la unidad colgando de
     * quien nunca la tuvo, y el traslado es justo el hecho que decide quién responde por ella.
     *
     * <p>La regla vive aquí y no en el esquema porque expresarla en SQL exigiría un {@code CHECK}
     * que cruza tres tablas —unidad, área y sede— para comparar dos clientes que ninguna de ellas
     * guarda junta. Es el mismo caso que "no abrir un área en una sede cerrada", que también vive
     * en un servicio.
     *
     * <p>El cliente de cada área lo responde {@code client} en una sola llamada: este módulo no
     * camina la jerarquía área → sede → cliente, que es interna de aquel contexto.
     */
    private void requireSameClient(
            ClientEquipment unidad, UUID idAreaDestino, Function<UUID, UUID> clienteDelArea) {
        UUID clienteDestino = clienteDelArea.apply(idAreaDestino);
        UUID clienteActual = clienteDelArea.apply(unidad.getIdAreaServicio());

        if (!Objects.equals(clienteActual, clienteDestino)) {
            throw new CrossClientRelocationException(
                    unidad.getId(), idAreaDestino, clienteActual, clienteDestino);
        }
    }

    /**
     * Un equipo no se instala donde ya no se opera.
     *
     * <p>Sin restricción de alcance: el alcance acota lecturas, y instalar o trasladar un equipo —uno o un lote—
     * exige {@code equipment.assign}, que solo tienen los ingenieros y los administradores.
     */
    private void requireActiveServiceArea(UUID idAreaServicio) {
        ServiceArea area = serviceAreaServicePort.findById(idAreaServicio, ReadScope.unrestricted());

        if (!area.isEstadoActivo()) {
            throw new IllegalArgumentException(
                    "No se puede situar un equipo en un area de servicio cerrada: " + idAreaServicio);
        }
    }

    private ClientEquipment persistAndPublish(ClientEquipment unidad) {
        ClientEquipment guardada = clientEquipmentPersistencePort.save(unidad);
        eventDispatcherPort.dispatchAll(unidad.pullEvents());

        return guardada;
    }
}

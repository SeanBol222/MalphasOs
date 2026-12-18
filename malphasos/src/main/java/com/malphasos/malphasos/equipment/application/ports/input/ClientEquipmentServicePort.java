package com.malphasos.malphasos.equipment.application.ports.input;

import com.malphasos.malphasos.equipment.application.model.clientEquipment.ClientEquipmentUsage;
import com.malphasos.malphasos.equipment.application.model.clientEquipment.RelocationOutcome;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.CorrectClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.DecommissionClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RegisterClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RelocateClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RelocateManyClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.UpdateClientEquipmentCommand;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Casos de uso sobre las unidades que poseen los clientes. */
public interface ClientEquipmentServicePort {

    /**
     * Los equipos instalados que quien consulta tiene derecho a ver.
     *
     * <p>Un equipo no guarda su cliente: guarda su área. El alcance se traduce a áreas preguntando
     * al módulo de clientes, que es el dueño de ese camino.
     */
    List<ClientEquipment> findAll(ReadScope alcance);

    /**
     * Un equipo instalado, si cuelga de un cliente del alcance.
     *
     * @throws com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentNotFoundException si
     *     no existe o si queda fuera del alcance
     */
    ClientEquipment findById(UUID id, ReadScope alcance);

    /**
     * El tipo de equipo de cada unidad, en una consulta: lo que una orden necesita para repartir sus
     * patrones por tipo (V60). Sin restricción —resuelve la forma del catálogo, no datos de un
     * cliente— y sin las que no existen.
     */
    Map<UUID, UUID> equipmentTypesOf(Collection<UUID> idsEquipos);

    /** Inventario de un área de servicio. */
    /**
     * Los equipos de un área, si el área entra en el alcance.
     *
     * <p>La comprobación la hace el propio módulo de clientes al resolver el área: aquí basta con
     * pasarle el alcance.
     */
    List<ClientEquipment> findByServiceArea(UUID idAreaServicio, ReadScope alcance);

    ClientEquipment register(RegisterClientEquipmentCommand command);

    /**
     * Traslada una unidad a otra área de servicio, que debe estar abierta y ser del mismo cliente.
     *
     * <p>Entre sedes del mismo cliente sí se puede; cruzar de cliente no.
     *
     * @throws com.malphasos.malphasos.equipment.domain.exception.CrossClientRelocationException si
     *     el área de destino es de otro cliente
     */
    ClientEquipment relocate(RelocateClientEquipmentCommand command);

    /**
     * Traslada varias unidades a la misma área, equipo por equipo (2026-12-18): con las reglas del traslado de
     * uno, y un rechazado no impide trasladar a los demás.
     *
     * @throws com.malphasos.malphasos.client.domain.exception.ServiceAreaNotFoundException si el área de
     *     destino no existe
     * @throws IllegalArgumentException si el área de destino está cerrada, o la lista va vacía, pasa de 500,
     *     trae un nulo o repite un equipo
     */
    RelocationOutcome relocateMany(RelocateManyClientEquipmentCommand command);

    ClientEquipment update(UpdateClientEquipmentCommand command);

    /**
     * Qué cita a la unidad: reportes, foto e intervenciones externas, también retirados (2026-12-05). Lo pide
     * la ventana de edición al abrirse, para saber si el modelo y la serie se pueden corregir.
     */
    ClientEquipmentUsage usageOf(UUID id, ReadScope alcance);

    /**
     * Corrige el modelo y la serie de una unidad que nada cita (2026-12-05).
     *
     * @throws com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentInUseException si algo la cita
     * @throws com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentSerialTakenException si otra
     *         unidad de ese modelo ya tiene esa serie
     */
    ClientEquipment correct(CorrectClientEquipmentCommand command);

    /** Da de baja la unidad sin borrarla. */
    void decommission(DecommissionClientEquipmentCommand command);
}

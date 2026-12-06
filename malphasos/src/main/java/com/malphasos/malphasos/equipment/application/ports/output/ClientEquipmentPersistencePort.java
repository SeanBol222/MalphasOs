package com.malphasos.malphasos.equipment.application.ports.output;

import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import java.util.List;
import java.util.Map;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/** Almacén de las unidades que poseen los clientes. */
public interface ClientEquipmentPersistencePort {

    List<ClientEquipment> findAll();

    Optional<ClientEquipment> findById(UUID id);

    /** Inventario de un área de servicio: lo que hay instalado en ella. */
    List<ClientEquipment> findByServiceArea(UUID idAreaServicio);

    /** Los equipos instalados en cualquiera de estas áreas, para resolver un listado acotado. */
    List<ClientEquipment> findByServiceAreaIn(Collection<UUID> idsAreas);

    /**
     * El tipo de cada equipo, caminando modelo y equipo del catálogo en una consulta. Los que no existen
     * no aparecen.
     */
    Map<UUID, UUID> findEquipmentTypes(Collection<UUID> idsEquipos);

    /** Si alguna unidad, retirada o no, tiene ya ese código interno: el prefijo de su identificador (V64). */
    boolean codeTaken(String codigoInterno);

    /** Si otra unidad, retirada o no, tiene ya esa serie en ese modelo: lo prohíbe UQ_equipo_cliente_serie_por_modelo. */
    boolean serialTaken(UUID idModelo, String serie, UUID salvo);

    ClientEquipment save(ClientEquipment clientEquipment);
}

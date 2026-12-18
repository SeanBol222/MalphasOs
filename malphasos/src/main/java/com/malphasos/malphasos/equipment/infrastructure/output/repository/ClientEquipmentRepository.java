package com.malphasos.malphasos.equipment.infrastructure.output.repository;

import com.malphasos.malphasos.equipment.infrastructure.output.entities.ClientEquipmentEntity;
import java.util.List;
import java.util.Collection;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClientEquipmentRepository extends JpaRepository<ClientEquipmentEntity, UUID> {

    List<ClientEquipmentEntity> findByIdAreaServicio(UUID idAreaServicio);

    List<ClientEquipmentEntity> findByIdAreaServicioIn(Collection<UUID> idsAreas);

    /** Si el prefijo ya lo tiene alguna unidad. Nativa: es la misma expresión que el índice de V64. */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM equipo_cliente"
            + " WHERE left(k_id_equipo_cliente::text, 6) = lower(:codigo))", nativeQuery = true)
    boolean existsByCodigo(@Param("codigo") String codigo);

    boolean existsByIdModeloAndSerieAndIdNot(UUID idModelo, String serie, UUID id);

    /** Si el área tiene algún equipo vigente: lo que impide cerrarla (2026-12-18). */
    boolean existsByIdAreaServicioAndEstadoActivoTrue(UUID idAreaServicio);
}

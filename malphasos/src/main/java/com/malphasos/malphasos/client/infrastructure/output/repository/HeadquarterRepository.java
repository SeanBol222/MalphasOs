package com.malphasos.malphasos.client.infrastructure.output.repository;

import com.malphasos.malphasos.client.application.model.HeadquarterLocation;
import com.malphasos.malphasos.client.infrastructure.output.entities.HeadquarterEntity;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HeadquarterRepository extends JpaRepository<HeadquarterEntity, UUID> {

    List<HeadquarterEntity> findByIdCliente(UUID idCliente);

    List<HeadquarterEntity> findByIdClienteIn(Collection<UUID> idsClientes);

    /**
     * Sede y cliente de cada sede pedida. Sin filtrar por estado: una orden de una sede que cerró sigue
     * diciendo dónde se hizo.
     */
    @Query("""
            select new com.malphasos.malphasos.client.application.model.HeadquarterLocation(
                s.id, s.nombre, c.id, c.razonSocial)
            from HeadquarterEntity s, ClientEntity c
            where s.idCliente = c.id
              and s.id in :idsSedes
            """)
    List<HeadquarterLocation> locate(@Param("idsSedes") Collection<UUID> idsSedes);
}

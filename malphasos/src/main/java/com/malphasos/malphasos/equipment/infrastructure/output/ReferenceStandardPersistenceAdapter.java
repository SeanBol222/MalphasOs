package com.malphasos.malphasos.equipment.infrastructure.output;

import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardPersistencePort;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.equipment.infrastructure.output.entities.ReferenceStandardEntity;
import com.malphasos.malphasos.equipment.infrastructure.output.repository.ReferenceStandardRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementa el almacén de equipos patrón sobre JPA, con el mapeo a mano como en todo agregado.
 *
 * <p><b>Las incertidumbres del certificado van con SQL</b> (V70) y no como una colección de la entidad: se
 * reescriben enteras, y una colección con eliminación de huérfanos las guardaría insertando antes de
 * borrar, de modo que reemplazar la incertidumbre de una unidad por otra de la misma unidad chocaría con su
 * propia llave. Con el borrado primero no hay orden que adivinar. Por la misma razón el adaptador es
 * {@code @Transactional}: leer o escribir el agregado toca dos tablas.
 */
@Component
@RequiredArgsConstructor
public class ReferenceStandardPersistenceAdapter implements ReferenceStandardPersistencePort {

    private final ReferenceStandardRepository referenceStandardRepository;
    private final JdbcTemplate jdbcTemplate;

    /** Por nombre, sin distinguir mayúsculas: es como se buscan en una lista. */
    @Override
    @Transactional(readOnly = true)
    public List<ReferenceStandard> findAll() {
        List<ReferenceStandardEntity> entidades = referenceStandardRepository.findAll();
        Map<UUID, List<StandardUncertainty>> incertidumbres = incertidumbresDe(entidades);

        return entidades.stream()
                .map(entity -> toDomain(entity, incertidumbres.getOrDefault(entity.getId(), List.of())))
                .sorted(Comparator.comparing(ReferenceStandard::getNombre, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ReferenceStandard> findById(UUID id) {
        return referenceStandardRepository.findById(id).map(this::toDomain);
    }

    /** El candado con SQL, y la lectura por JPA después, ya con la fila bloqueada. */
    @Override
    @Transactional
    public Optional<ReferenceStandard> findByIdForUpdate(UUID id) {
        boolean existe = !jdbcTemplate.queryForList(
                "SELECT 1 FROM equipo_patron WHERE k_id_equipo_patron = ? FOR UPDATE", Integer.class, id).isEmpty();

        return existe ? referenceStandardRepository.findById(id).map(this::toDomain) : Optional.empty();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ReferenceStandard> findActiveBySerie(String serie) {
        return referenceStandardRepository.findBySerieAndEstadoActivoTrue(serie).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ReferenceStandard> findActiveByCodigoInterno(String codigoInterno) {
        return referenceStandardRepository.findByCodigoInternoAndEstadoActivoTrue(codigoInterno)
                .map(this::toDomain);
    }

    @Override
    @Transactional
    public ReferenceStandard save(ReferenceStandard patron) {
        ReferenceStandardSheet ficha = patron.getFicha();
        // saveAndFlush: las incertidumbres apuntan a la fila del patrón, que en un alta aun no se escribio.
        ReferenceStandardEntity guardada = referenceStandardRepository.saveAndFlush(new ReferenceStandardEntity(
                patron.getId(), patron.getNombre(), patron.getMarca(), patron.getSerie(),
                patron.getCertificado(), patron.getVencimientoCertificado(), ficha.modelo(), ficha.codigoInterno(),
                ficha.rango(), ficha.resolucion(), ficha.fechaCalibracion(), ficha.empresaCalibradora(),
                patron.isEstadoActivo(), patron.getHuellaCertificado()));

        jdbcTemplate.update("DELETE FROM incertidumbre_patron WHERE k_id_equipo_patron = ?", patron.getId());
        for (StandardUncertainty incertidumbre : patron.getIncertidumbres()) {
            jdbcTemplate.update(
                    """
                    INSERT INTO incertidumbre_patron
                        (k_id_equipo_patron, k_id_unidad_medida, d_incertidumbre, d_factor_cobertura)
                    VALUES (?, ?, ?, ?)
                    """,
                    patron.getId(), incertidumbre.idUnidad(), incertidumbre.incertidumbre(),
                    incertidumbre.factorCobertura());
        }

        return toDomain(guardada);
    }

    private ReferenceStandard toDomain(ReferenceStandardEntity entity) {
        return toDomain(entity, incertidumbresDe(List.of(entity)).getOrDefault(entity.getId(), List.of()));
    }

    /** Las incertidumbres de los patrones dados, en una consulta: las de uno solo, o todas si son varios. */
    private Map<UUID, List<StandardUncertainty>> incertidumbresDe(Collection<ReferenceStandardEntity> entidades) {
        Map<UUID, List<StandardUncertainty>> porPatron = new HashMap<>();

        if (entidades.isEmpty()) {
            return porPatron;
        }

        boolean unoSolo = entidades.size() == 1;

        jdbcTemplate.query(
                "SELECT k_id_equipo_patron, k_id_unidad_medida, d_incertidumbre, d_factor_cobertura"
                        + " FROM incertidumbre_patron" + (unoSolo ? " WHERE k_id_equipo_patron = ?" : ""),
                ps -> {
                    if (unoSolo) {
                        ps.setObject(1, entidades.iterator().next().getId());
                    }
                },
                fila -> {
                    porPatron.computeIfAbsent(fila.getObject("k_id_equipo_patron", UUID.class), id -> new ArrayList<>())
                            .add(new StandardUncertainty(
                                    fila.getObject("k_id_unidad_medida", UUID.class),
                                    fila.getBigDecimal("d_incertidumbre"), fila.getBigDecimal("d_factor_cobertura")));
                });

        return porPatron;
    }

    private static ReferenceStandard toDomain(ReferenceStandardEntity entity, List<StandardUncertainty> incertidumbres) {
        return ReferenceStandard.rehydrate(entity.getId(), entity.getNombre(), entity.getMarca(), entity.getSerie(),
                entity.getCertificado(), entity.getVencimientoCertificado(),
                new ReferenceStandardSheet(entity.getModelo(), entity.getCodigoInterno(), entity.getRango(),
                        entity.getResolucion(), entity.getFechaCalibracion(), entity.getEmpresaCalibradora()),
                entity.isEstadoActivo(), incertidumbres, entity.getHuellaCertificado());
    }
}

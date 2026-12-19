package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import com.malphasos.malphasos.equipment.application.ports.output.PreviousCertificatePort;
import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import java.sql.Date;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Los certificados anteriores de cada patrón (V77) sobre {@code certificado_anterior_patron}, con SQL. */
@Component
@RequiredArgsConstructor
public class PreviousCertificatePersistenceAdapter implements PreviousCertificatePort {

    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    public void save(PreviousCertificate anterior) {
        jdbcTemplate.update(
                """
                INSERT INTO certificado_anterior_patron (k_id_certificado_anterior, k_id_equipo_patron, n_certificado,
                                                         n_empresa_calibradora, f_calibracion, f_vencimiento,
                                                         k_huella_certificado, f_reemplazado)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                anterior.id(), anterior.idPatron(), anterior.certificado(), anterior.empresaCalibradora(),
                anterior.fechaCalibracion() == null ? null : Date.valueOf(anterior.fechaCalibracion()),
                Date.valueOf(anterior.vencimiento()), anterior.huellaCertificado(),
                Timestamp.from(anterior.reemplazado()));
    }

    /** El más reciente primero; a igual instante, por identificador, para que el orden no cambie entre dos lecturas. */
    @Override
    @Transactional(readOnly = true)
    public Map<UUID, List<PreviousCertificate>> findByStandards(Collection<UUID> idsPatron) {
        Map<UUID, List<PreviousCertificate>> porPatron = new HashMap<>();
        if (idsPatron.isEmpty()) {
            return porPatron;
        }

        jdbcTemplate.query(
                """
                SELECT k_id_certificado_anterior, k_id_equipo_patron, n_certificado, n_empresa_calibradora,
                       f_calibracion, f_vencimiento, k_huella_certificado, f_reemplazado
                  FROM certificado_anterior_patron
                 WHERE k_id_equipo_patron = ANY (?)
                 ORDER BY f_reemplazado DESC, k_id_certificado_anterior
                """,
                ps -> ps.setArray(1, ps.getConnection().createArrayOf("uuid", idsPatron.toArray())),
                fila -> {
                    Date calibracion = fila.getDate("f_calibracion");
                    PreviousCertificate anterior = new PreviousCertificate(
                            fila.getObject("k_id_certificado_anterior", UUID.class),
                            fila.getObject("k_id_equipo_patron", UUID.class), fila.getString("n_certificado"),
                            fila.getString("n_empresa_calibradora"),
                            calibracion == null ? null : calibracion.toLocalDate(),
                            fila.getDate("f_vencimiento").toLocalDate(), fila.getString("k_huella_certificado"),
                            fila.getTimestamp("f_reemplazado").toInstant());
                    porPatron.computeIfAbsent(anterior.idPatron(), id -> new ArrayList<>()).add(anterior);
                });

        return porPatron;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsWithFile(UUID idPatron, String huella) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM certificado_anterior_patron"
                        + " WHERE k_id_equipo_patron = ? AND k_huella_certificado = ?)",
                Boolean.class, idPatron, huella));
    }
}

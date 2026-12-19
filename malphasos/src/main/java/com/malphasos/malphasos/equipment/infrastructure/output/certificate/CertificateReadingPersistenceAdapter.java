package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import com.malphasos.malphasos.equipment.application.ports.output.CertificateReadingPort;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateProposal;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReading;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingFailure;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateReadingState;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ConfirmedCertificate;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Las lecturas de los certificados (V77) sobre {@code lectura_certificado}, con SQL. Lo propuesto y lo confirmado van
 * como {@code jsonb}: son datos de esa operación, que nadie consulta por dentro, y lo que la IA devolvió se guarda
 * como dato (R12).
 */
@Component
@RequiredArgsConstructor
public class CertificateReadingPersistenceAdapter implements CertificateReadingPort {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final String COLUMNAS = """
            k_id_lectura, k_id_equipo_patron, k_huella_certificado, n_estado, n_motivo, n_modelo, t_propuesta,
            t_confirmado, i_tokens_entrada, i_tokens_salida, f_lectura, k_id_operador, f_confirmado,
            k_id_operador_confirmo
            """;

    private final JdbcTemplate jdbcTemplate;

    /**
     * Nueva, o con lo que cambió. Una confirmada no se vuelve a escribir: ningún guardado tardío —el de una lectura que
     * terminó después de que alguien la confirmara— puede deshacer una confirmación.
     */
    @Override
    @Transactional
    public void save(CertificateReading lectura) {
        jdbcTemplate.update(
                """
                INSERT INTO lectura_certificado (k_id_lectura, k_id_equipo_patron, k_huella_certificado, n_estado,
                                                 n_motivo, n_modelo, t_propuesta, t_confirmado, i_tokens_entrada,
                                                 i_tokens_salida, f_lectura, k_id_operador, f_confirmado,
                                                 k_id_operador_confirmo)
                VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), ?, ?, ?, ?, ?, ?)
                ON CONFLICT (k_id_lectura) DO UPDATE SET
                    n_estado = EXCLUDED.n_estado,
                    n_motivo = EXCLUDED.n_motivo,
                    t_propuesta = EXCLUDED.t_propuesta,
                    t_confirmado = EXCLUDED.t_confirmado,
                    i_tokens_entrada = EXCLUDED.i_tokens_entrada,
                    i_tokens_salida = EXCLUDED.i_tokens_salida,
                    f_confirmado = EXCLUDED.f_confirmado,
                    k_id_operador_confirmo = EXCLUDED.k_id_operador_confirmo
                WHERE lectura_certificado.n_estado <> 'CONFIRMADA'
                """,
                lectura.getId(), lectura.getIdPatron(), lectura.getHuella(), lectura.getEstado().name(),
                lectura.getMotivo() == null ? null : lectura.getMotivo().name(), lectura.getModelo(),
                lectura.getPropuesta() == null ? null : JSON.writeValueAsString(lectura.getPropuesta()),
                lectura.getConfirmado() == null ? null : JSON.writeValueAsString(lectura.getConfirmado()),
                lectura.getTokensEntrada(), lectura.getTokensSalida(), instante(lectura.getFechaLectura()),
                lectura.getIdOperador(), instante(lectura.getFechaConfirmado()), lectura.getIdOperadorConfirmo());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CertificateReading> findById(UUID id) {
        return jdbcTemplate.query("SELECT " + COLUMNAS + " FROM lectura_certificado WHERE k_id_lectura = ?",
                CertificateReadingPersistenceAdapter::lectura, id).stream().findFirst();
    }

    /** Solo dentro de una transacción tiene sentido: el bloqueo dura lo que ella. */
    @Override
    @Transactional
    public Optional<CertificateReading> findByIdForUpdate(UUID id) {
        return jdbcTemplate.query(
                "SELECT " + COLUMNAS + " FROM lectura_certificado WHERE k_id_lectura = ? FOR UPDATE",
                CertificateReadingPersistenceAdapter::lectura, id).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsForStandardWithFile(UUID idPatron, String huella) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM lectura_certificado"
                        + " WHERE k_id_equipo_patron = ? AND k_huella_certificado = ?)",
                Boolean.class, idPatron, huella));
    }

    /** Un candado de la transacción con una llave propia: solo lo toman las subidas que van a leer. */
    @Override
    @Transactional
    public long lockAndCountReadSince(Instant desde) {
        jdbcTemplate.query("SELECT pg_advisory_xact_lock(hashtext('lectura_certificado.tope'))", fila -> { });
        Long cuantas = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM lectura_certificado WHERE n_modelo IS NOT NULL AND f_lectura >= ?",
                Long.class, Timestamp.from(desde));

        return cuantas == null ? 0 : cuantas;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Instant> oldestReadSince(Instant desde) {
        Timestamp masAntigua = jdbcTemplate.queryForObject(
                "SELECT min(f_lectura) FROM lectura_certificado WHERE n_modelo IS NOT NULL AND f_lectura >= ?",
                Timestamp.class, Timestamp.from(desde));

        return Optional.ofNullable(masAntigua).map(Timestamp::toInstant);
    }

    private static Timestamp instante(Instant instante) {
        return instante == null ? null : Timestamp.from(instante);
    }

    private static Instant instante(ResultSet fila, String columna) throws SQLException {
        Timestamp valor = fila.getTimestamp(columna);
        return valor == null ? null : valor.toInstant();
    }

    private static Integer entero(ResultSet fila, String columna) throws SQLException {
        int valor = fila.getInt(columna);
        return fila.wasNull() ? null : valor;
    }

    private static CertificateReading lectura(ResultSet fila, int n) throws SQLException {
        String motivo = fila.getString("n_motivo");
        String propuesta = fila.getString("t_propuesta");
        String confirmado = fila.getString("t_confirmado");

        return CertificateReading.rehydrate(
                fila.getObject("k_id_lectura", UUID.class), fila.getObject("k_id_equipo_patron", UUID.class),
                fila.getString("k_huella_certificado"), CertificateReadingState.valueOf(fila.getString("n_estado")),
                motivo == null ? null : CertificateReadingFailure.valueOf(motivo), fila.getString("n_modelo"),
                propuesta == null ? null : JSON.readValue(propuesta, CertificateProposal.class),
                confirmado == null ? null : JSON.readValue(confirmado, ConfirmedCertificate.class),
                entero(fila, "i_tokens_entrada"), entero(fila, "i_tokens_salida"), instante(fila, "f_lectura"),
                fila.getObject("k_id_operador", UUID.class), instante(fila, "f_confirmado"),
                fila.getObject("k_id_operador_confirmo", UUID.class));
    }
}

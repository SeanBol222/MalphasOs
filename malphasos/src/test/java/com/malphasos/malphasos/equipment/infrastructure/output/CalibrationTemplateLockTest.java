package com.malphasos.malphasos.equipment.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Que leer una calibración para escribirla bloquea de verdad su fila (V75, R2), contra PostgreSQL real: mientras una
 * transacción la tiene leída con {@code findByIdForUpdate}, otra conexión no puede tomarla. Sin transacción de prueba
 * —la fila tiene que estar confirmada para que otra conexión la vea—, así que borra lo que inserta.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class CalibrationTemplateLockTest {

    @Autowired private CalibrationTemplatePersistenceAdapter adapter;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private DataSource dataSource;
    @Autowired private TransactionTemplate transactionTemplate;

    private UUID calibracion;

    @BeforeEach
    void unaCalibracionConfirmada() {
        UUID unidad = jdbcTemplate.queryForObject("SELECT k_id_unidad_medida FROM unidad_medida LIMIT 1", UUID.class);
        calibracion = adapter.save(CalibrationTemplate.create("Bloqueo " + System.nanoTime(),
                CalibrationFamily.TERMOMETRIA, "Comparación directa",
                List.of(new ParameterDraft(null, "Temperatura", unidad, false, List.of(new TestDraft(
                        CalibrationShape.EXACTITUD, null, null,
                        List.of(new PointDraft(new BigDecimal("20"), null, new BigDecimal("0.5"), false))))))))
                .getId();
    }

    @AfterEach
    void borrar() {
        jdbcTemplate.update("""
                DELETE FROM punto_calibracion WHERE k_id_prueba_calibracion IN (
                    SELECT pr.k_id_prueba_calibracion FROM prueba_calibracion pr
                    JOIN parametro_calibracion pa ON pa.k_id_parametro_calibracion = pr.k_id_parametro_calibracion
                    WHERE pa.k_id_plantilla_calibracion = ?)
                """, calibracion);
        jdbcTemplate.update("""
                DELETE FROM prueba_calibracion WHERE k_id_parametro_calibracion IN (
                    SELECT k_id_parametro_calibracion FROM parametro_calibracion WHERE k_id_plantilla_calibracion = ?)
                """, calibracion);
        jdbcTemplate.update("DELETE FROM parametro_calibracion WHERE k_id_plantilla_calibracion = ?", calibracion);
        jdbcTemplate.update("DELETE FROM plantilla_calibracion WHERE k_id_plantilla_calibracion = ?", calibracion);
    }

    /** Intenta tomar la fila desde otra conexión, sin esperar: lanza si alguien la tiene. */
    private void tomarSinEsperar() throws SQLException {
        try (Connection otra = dataSource.getConnection();
                PreparedStatement consulta = otra.prepareStatement("SELECT 1 FROM plantilla_calibracion"
                        + " WHERE k_id_plantilla_calibracion = ? FOR UPDATE NOWAIT")) {
            consulta.setObject(1, calibracion);
            consulta.executeQuery().close();
        }
    }

    @Test
    @DisplayName("mientras una transacción la lee para escribirla, otra conexión no puede tomarla; al terminar, sí")
    void bloqueaLaFila() throws SQLException {
        transactionTemplate.executeWithoutResult(estado -> {
            assertThat(adapter.findByIdForUpdate(calibracion)).isPresent();

            assertThatThrownBy(this::tomarSinEsperar)
                    .isInstanceOf(SQLException.class)
                    .satisfies(e -> assertThat(((SQLException) e).getSQLState()).isEqualTo("55P03"));
        });

        tomarSinEsperar();
    }

    @Test
    @DisplayName("leer sin bloquear no la toma")
    void leerNoBloquea() {
        transactionTemplate.executeWithoutResult(estado -> {
            assertThat(adapter.findById(calibracion)).isPresent();

            org.assertj.core.api.Assertions.assertThatCode(this::tomarSinEsperar).doesNotThrowAnyException();
        });
    }
}

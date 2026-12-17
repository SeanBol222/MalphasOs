package com.malphasos.malphasos.workorder;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.time.LocalDate;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Comprueba cómo `V69` deja sin periodicidad a los correctivos que ya había (2026-12-09): un correctivo es lo que
 * se dañó y se arregla en el momento, y no se repite; las demás órdenes conservan la suya. Ronda completa antes de
 * la versión (2026-12-16): la migración solo se había probado sobre una base vacía.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class CorrectiveWithoutPeriodicityMigrationTest {

    private static final String ESQUEMA = "prueba_v69";

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbcTemplate;

    @AfterEach
    void borrarEsquema() {
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + ESQUEMA + " CASCADE");
    }

    private void migrarHasta(String version) {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(ESQUEMA)
                .locations("classpath:db/migration")
                .target(version)
                .load()
                .migrate();
    }

    private UUID unaOrden(UUID sede, String periodicidad, String tipoServicio) {
        UUID orden = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".orden_trabajo (k_id_orden_trabajo, k_id_sede,"
                + " f_fecha_mantenimiento, n_periodicidad, t_tipo_servicio) VALUES (?, ?, ?, ?, ?)",
                orden, sede, LocalDate.of(2026, 11, 20), periodicidad, tipoServicio);
        return orden;
    }

    private String periodicidadDe(UUID orden) {
        return jdbcTemplate.queryForObject("SELECT n_periodicidad FROM " + ESQUEMA + ".orden_trabajo"
                + " WHERE k_id_orden_trabajo = ?", String.class, orden);
    }

    @Test
    @DisplayName("los correctivos pierden la periodicidad que traian; un preventivo y una calibracion la conservan")
    void losCorrectivosSeQuedanSinPeriodicidad() {
        migrarHasta("68");
        UUID ciudad = jdbcTemplate.queryForObject("SELECT k_id_ciudad FROM " + ESQUEMA + ".ciudad LIMIT 1", UUID.class);
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".cliente (k_id_cliente, k_documento, n_tipo_identificacion,"
                + " n_razon_social, n_sigla) VALUES (?, '900123', 'NIT_juridico', 'Hospital', 'HOSP')", cliente);
        UUID sede = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".sede (k_id_sede, n_nombre_sede, t_calle, t_carrera,"
                + " t_numero, k_id_cliente, k_id_ciudad) VALUES (?, 'Norte', '1', '2', '3', ?, ?)", sede, cliente, ciudad);
        UUID correctivo = unaOrden(sede, "MENSUAL", "CORRECTIVO");
        UUID preventivo = unaOrden(sede, "TRIMESTRAL", "PREVENTIVO");
        UUID calibracion = unaOrden(sede, "ANUAL", "CALIBRACION");

        migrarHasta("69");

        assertThat(periodicidadDe(correctivo)).isNull();
        assertThat(periodicidadDe(preventivo)).isEqualTo("TRIMESTRAL");
        assertThat(periodicidadDe(calibracion)).isEqualTo("ANUAL");
    }
}

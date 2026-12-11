package com.malphasos.malphasos.company;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.util.Map;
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
 * Comprueba que `V73` añade la aclaración del informe de calibración sin inventarla (2026-12-11): la empresa que ya
 * existe la recibe nula —no copia la del informe técnico, que es justo la que no vale en una calibración— y lo demás
 * queda como estaba.
 *
 * <p>Migra un esquema aparte hasta `V72`, siembra la empresa, y aplica `V73`, como la prueba de `V44`.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class CompanyCalibrationDisclaimerMigrationTest {

    private static final String ESQUEMA = "prueba_v73";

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

    @Test
    @DisplayName("la empresa que ya está recibe la columna nula, y su aclaración del informe técnico intacta")
    void nulaSinCopiar() {
        migrarHasta("72");
        UUID empresa = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".empresa (k_id_empresa, n_nombre, t_aclaracion, t_garantia)"
                + " VALUES (?, 'Ejemplo', 'Mantenimiento realizado bajo el protocolo de la empresa.', 'La garantía')",
                empresa);

        migrarHasta("73");

        Map<String, Object> fila = jdbcTemplate.queryForMap(
                "SELECT t_aclaracion, t_aclaracion_calibracion, t_garantia FROM " + ESQUEMA
                        + ".empresa WHERE k_id_empresa = ?",
                empresa);
        assertThat(fila.get("t_aclaracion_calibracion")).isNull();
        assertThat(fila.get("t_aclaracion")).isEqualTo("Mantenimiento realizado bajo el protocolo de la empresa.");
        assertThat(fila.get("t_garantia")).isEqualTo("La garantía");
    }

    @Test
    @DisplayName("la columna es opcional, de hasta 2000 caracteres y sin valor por defecto")
    void columna() {
        migrarHasta("73");

        Map<String, Object> columna = jdbcTemplate.queryForMap(
                "SELECT is_nullable, character_maximum_length, column_default FROM information_schema.columns"
                        + " WHERE table_schema = ? AND table_name = 'empresa'"
                        + " AND column_name = 't_aclaracion_calibracion'",
                ESQUEMA);
        assertThat(columna.get("is_nullable")).isEqualTo("YES");
        assertThat(columna.get("character_maximum_length")).isEqualTo(2000);
        assertThat(columna.get("column_default")).isNull();
    }
}

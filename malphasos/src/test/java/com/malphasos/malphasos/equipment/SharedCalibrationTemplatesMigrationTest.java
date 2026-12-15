package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Comprueba {@code V75} (2026-12-14) sobre datos, en un esquema aparte en {@code V74}: cada plantilla de un tipo pasa a
 * ser una calibración con el identificador y el nombre de su tipo, su familia sale de la magnitud de sus parámetros
 * —masa, balanzas; temperatura y humedad, termometría—, la vigente queda asociada a su tipo y la retirada no, y sus
 * parámetros cuelgan de la calibración. Una plantilla que no cabe en ninguna familia tumba la migración con un mensaje
 * que lo dice, sin tocar nada.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SharedCalibrationTemplatesMigrationTest {

    private static final String ESQUEMA = "prueba_v75";
    private static final String S = ESQUEMA + ".";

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

    @BeforeEach
    void unEsquemaEnV74() {
        migrarHasta("74");
    }

    private UUID unTipo(String nombre) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo,"
                + " t_definicion_tecnica, t_recomendaciones_cuidado, t_tecnologia_predominante)"
                + " VALUES (?, ?, 'd', 'r', 'ELECTRONICA')", id, nombre);
        return id;
    }

    /** La plantilla de V70 de ese tipo, con un parámetro por unidad, vigentes o no. */
    private UUID unaPlantilla(String tipo, boolean vigente, String... simbolos) {
        UUID id = unTipo(tipo);
        jdbcTemplate.update("INSERT INTO " + S + "plantilla_calibracion (k_id_tipo_equipo, t_metodo_calibracion)"
                + " VALUES (?, 'Comparacion directa')", id);
        int orden = 0;
        for (String simbolo : simbolos) {
            orden++;
            int filas = jdbcTemplate.update("INSERT INTO " + S + "parametro_calibracion (k_id_parametro_calibracion,"
                    + " k_id_tipo_equipo, n_nombre, k_id_unidad_medida, i_orden, b_estado_activo)"
                    + " SELECT ?, ?, ?, k_id_unidad_medida, ?, ? FROM " + S + "unidad_medida"
                    + " WHERE n_simbolo_unidad = ? LIMIT 1",
                    UUID.randomUUID(), id, "Parametro " + orden, orden, vigente, simbolo);
            assertThat(filas).describedAs("la unidad " + simbolo + " esta sembrada").isEqualTo(1);
        }
        return id;
    }

    private Map<String, Object> calibracion(UUID id) {
        return jdbcTemplate.queryForMap("SELECT n_nombre, n_familia, b_estado_activo, t_metodo_calibracion FROM " + S
                + "plantilla_calibracion WHERE k_id_plantilla_calibracion = ?", id);
    }

    private List<UUID> tiposDe(UUID calibracion) {
        return jdbcTemplate.queryForList("SELECT k_id_tipo_equipo FROM " + S + "tipo_equipo_calibracion"
                + " WHERE k_id_plantilla_calibracion = ?", UUID.class, calibracion);
    }

    @Test
    @DisplayName("una plantilla de masa pasa a ser una calibracion de balanzas con el identificador y el nombre de su"
            + " tipo, asociada a el")
    void balanzas() {
        UUID bascula = unaPlantilla("Bascula de piso", true, "kg");

        migrarHasta("75");

        assertThat(calibracion(bascula)).containsEntry("n_nombre", "Bascula de piso")
                .containsEntry("n_familia", "BALANZAS")
                .containsEntry("b_estado_activo", true)
                .containsEntry("t_metodo_calibracion", "Comparacion directa");
        assertThat(tiposDe(bascula)).containsExactly(bascula);
    }

    @Test
    @DisplayName("una plantilla de temperatura y humedad pasa a ser de termometria, y sus parametros cuelgan de la"
            + " calibracion")
    void termometria() {
        UUID termohigrometro = unaPlantilla("Termohigrometro", true, "°C", "%HR");

        migrarHasta("75");

        assertThat(calibracion(termohigrometro)).containsEntry("n_familia", "TERMOMETRIA")
                .containsEntry("b_estado_activo", true);
        assertThat(tiposDe(termohigrometro)).containsExactly(termohigrometro);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM " + S + "parametro_calibracion"
                + " WHERE k_id_plantilla_calibracion = ?", Integer.class, termohigrometro)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM information_schema.columns"
                + " WHERE table_schema = ? AND table_name = 'parametro_calibracion'"
                + " AND column_name = 'k_id_tipo_equipo'", Integer.class, ESQUEMA)).isZero();
    }

    @Test
    @DisplayName("una plantilla retirada —sin parametros vigentes— queda retirada, con su familia y sin tipo")
    void retirada() {
        UUID retirada = unaPlantilla("Gramera", false, "g");

        migrarHasta("75");

        assertThat(calibracion(retirada)).containsEntry("n_familia", "BALANZAS")
                .containsEntry("b_estado_activo", false);
        assertThat(tiposDe(retirada)).isEmpty();
    }

    @Test
    @DisplayName("varias plantillas a la vez, y un tipo sin plantilla sigue sin calibracion")
    void variasALaVez() {
        UUID bascula = unaPlantilla("Bascula", true, "kg");
        UUID termometro = unaPlantilla("Termometro", true, "°C");
        UUID retirada = unaPlantilla("Balanza vieja", false, "kg");
        UUID sinPlantilla = unTipo("Monitor");

        migrarHasta("75");

        assertThat(jdbcTemplate.queryForList("SELECT k_id_tipo_equipo FROM " + S + "tipo_equipo_calibracion",
                UUID.class)).containsExactlyInAnyOrder(bascula, termometro);
        assertThat(calibracion(retirada)).containsEntry("b_estado_activo", false);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM " + S + "tipo_equipo_calibracion"
                + " WHERE k_id_tipo_equipo = ?", Integer.class, sinPlantilla)).isZero();
    }

    @Test
    @DisplayName("tras migrar, el esquema admite una calibracion nueva sin tipo y la asocia a varios")
    void esquemaNuevo() {
        UUID bascula = unaPlantilla("Bascula", true, "kg");
        migrarHasta("75");
        UUID otra = UUID.randomUUID();
        UUID otroTipo = unTipo("Bascula de mesa");

        jdbcTemplate.update("INSERT INTO " + S + "plantilla_calibracion (k_id_plantilla_calibracion, n_nombre,"
                + " n_familia, t_metodo_calibracion) VALUES (?, 'Bascula de mesa', 'BALANZAS', 'M')", otra);
        jdbcTemplate.update("INSERT INTO " + S + "tipo_equipo_calibracion (k_id_tipo_equipo,"
                + " k_id_plantilla_calibracion) VALUES (?, ?)", otroTipo, bascula);

        assertThat(tiposDe(bascula)).containsExactlyInAnyOrder(bascula, otroTipo);
        assertThat(calibracion(otra)).containsEntry("b_estado_activo", true);
    }

    @Test
    @DisplayName("una plantilla de presion no cabe en ninguna familia: la migracion falla diciendolo y no toca nada")
    void presionNoCabe() {
        UUID monitor = unaPlantilla("Monitor", true, "mmHg");
        unaPlantilla("Bascula", true, "kg");

        assertThatThrownBy(() -> migrarHasta("75"))
                .isInstanceOf(FlywayException.class)
                .hasMessageContaining("V75: 1 plantillas de calibración no caben en ninguna familia");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM information_schema.tables"
                + " WHERE table_schema = ? AND table_name = 'tipo_equipo_calibracion'", Integer.class, ESQUEMA))
                .isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM " + S + "plantilla_calibracion"
                + " WHERE k_id_tipo_equipo = ?", Integer.class, monitor)).isEqualTo(1);
    }

    @Test
    @DisplayName("una plantilla que mezcla masa y temperatura no cabe en ninguna familia")
    void mezclaNoCabe() {
        unaPlantilla("Incubadora con balanza", true, "kg", "°C");

        assertThatThrownBy(() -> migrarHasta("75"))
                .isInstanceOf(FlywayException.class)
                .hasMessageContaining("no caben en ninguna familia");
    }

    @Test
    @DisplayName("una plantilla sin ningun parametro, ni vigente ni retirado, no cabe en ninguna familia")
    void sinParametrosNoCabe() {
        unaPlantilla("Plantilla vacia", true);

        assertThatThrownBy(() -> migrarHasta("75"))
                .isInstanceOf(FlywayException.class)
                .hasMessageContaining("no caben en ninguna familia");
    }
}

package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;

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

    /** La plantilla de V70 de ese tipo, sin parámetros. */
    private UUID unaPlantillaVacia(String tipo) {
        UUID id = unTipo(tipo);
        jdbcTemplate.update("INSERT INTO " + S + "plantilla_calibracion (k_id_tipo_equipo, t_metodo_calibracion)"
                + " VALUES (?, 'Comparacion directa')", id);
        return id;
    }

    /** Un parámetro de la plantilla, con ese nombre y esa unidad, vigente o no. */
    private UUID unParametro(UUID plantilla, String nombre, String simbolo, boolean vigente) {
        UUID id = UUID.randomUUID();
        int orden = jdbcTemplate.queryForObject("SELECT count(*) + 1 FROM " + S + "parametro_calibracion"
                + " WHERE k_id_tipo_equipo = ?", Integer.class, plantilla);
        int filas = jdbcTemplate.update("INSERT INTO " + S + "parametro_calibracion (k_id_parametro_calibracion,"
                + " k_id_tipo_equipo, n_nombre, k_id_unidad_medida, i_orden, b_estado_activo)"
                + " SELECT ?, ?, ?, k_id_unidad_medida, ?, ? FROM " + S + "unidad_medida"
                + " WHERE n_simbolo_unidad = ? LIMIT 1", id, plantilla, nombre, orden, vigente, simbolo);
        assertThat(filas).describedAs("la unidad " + simbolo + " esta sembrada").isEqualTo(1);
        return id;
    }

    /** Una prueba de posiciones del parámetro, vigente o no. */
    private void unaPruebaDePosiciones(UUID parametro, boolean vigente) {
        jdbcTemplate.update("INSERT INTO " + S + "prueba_calibracion (k_id_prueba_calibracion,"
                + " k_id_parametro_calibracion, n_forma, i_repeticiones, d_carga, b_estado_activo)"
                + " VALUES (?, ?, 'POSICIONES', 1, 10, ?)", UUID.randomUUID(), parametro, vigente);
    }

    /**
     * La plantilla de V70 de ese tipo, con un parámetro por unidad, vigentes o no: «Masa» si hay uno solo y es de
     * masa, «Parametro N» en otro caso.
     */
    private UUID unaPlantilla(String tipo, boolean vigente, String... simbolos) {
        UUID id = unaPlantillaVacia(tipo);
        boolean unaMasa = simbolos.length == 1 && List.of("kg", "g", "mg").contains(simbolos[0]);
        int orden = 0;
        for (String simbolo : simbolos) {
            orden++;
            unParametro(id, unaMasa ? "Masa" : "Parametro " + orden, simbolo, vigente);
        }
        return id;
    }

    private String nombreDelParametro(UUID parametro) {
        return jdbcTemplate.queryForObject("SELECT n_nombre FROM " + S + "parametro_calibracion"
                + " WHERE k_id_parametro_calibracion = ?", String.class, parametro);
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

    /** La migración falla con la guarda; nada de V75 queda aplicado. */
    private String falla() {
        Throwable error = org.assertj.core.api.Assertions.catchThrowable(() -> migrarHasta("75"));
        assertThat(error).isInstanceOf(FlywayException.class);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM information_schema.tables"
                + " WHERE table_schema = ? AND table_name = 'tipo_equipo_calibracion'", Integer.class, ESQUEMA))
                .isZero();
        return error.getMessage();
    }

    @Test
    @DisplayName("una plantilla vigente de presion no cabe en ninguna familia: la migracion falla diciendo cuantas y"
            + " por que, y no toca nada")
    void presionNoCabe() {
        UUID monitor = unaPlantilla("Monitor", true, "mmHg");
        unaPlantilla("Bascula", true, "kg");

        assertThat(falla())
                .contains("V75: 1 plantilla(s) de calibración vigente(s) no cumplen las reglas de su familia")
                .contains("1 mezclan masa con otra magnitud o tienen una fuera de balanzas y termometría")
                .contains("0 de masa tienen más de un parámetro vigente")
                .contains("corríjalas antes de migrar")
                .doesNotContainIgnoringCase("retírelas");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM " + S + "plantilla_calibracion"
                + " WHERE k_id_tipo_equipo = ?", Integer.class, monitor)).isEqualTo(1);
    }

    @Test
    @DisplayName("una vigente que mezcla masa y temperatura no cabe en ninguna familia")
    void mezclaNoCabe() {
        unaPlantilla("Incubadora con balanza", true, "kg", "°C");

        assertThat(falla()).contains("1 mezclan masa con otra magnitud");
    }

    @Test
    @DisplayName("una balanza con dos parametros vigentes detiene la migracion")
    void balanzaConDosParametros() {
        unaPlantilla("Bascula doble", true, "kg", "g");

        assertThat(falla()).contains("V75: 1 plantilla(s)").contains("1 de masa tienen más de un parámetro vigente");
    }

    @Test
    @DisplayName("una balanza cuyo unico parametro vigente no se llama «Masa» detiene la migracion")
    void balanzaSinMasa() {
        UUID bascula = unaPlantillaVacia("Bascula");
        unParametro(bascula, "Peso", "kg", true);

        assertThat(falla()).contains("1 de masa tienen un único parámetro vigente que no se llama «Masa»");
    }

    @Test
    @DisplayName("una balanza con un parametro retirado de otro nombre y uno vigente «Masa» migra: solo cuenta lo"
            + " vigente")
    void balanzaConUnRetirado() {
        UUID bascula = unaPlantillaVacia("Bascula");
        unParametro(bascula, "Peso viejo", "g", false);
        unParametro(bascula, "Masa", "kg", true);

        migrarHasta("75");

        assertThat(calibracion(bascula)).containsEntry("n_familia", "BALANZAS").containsEntry("b_estado_activo", true);
    }

    @Test
    @DisplayName("el unico parametro vigente de una balanza que solo cambia en mayusculas o espacios se renombra"
            + " «Masa»")
    void balanzaSeRenombra() {
        UUID bascula = unaPlantillaVacia("Bascula");
        UUID parametro = unParametro(bascula, " MASA ", "kg", true);
        UUID otra = unaPlantillaVacia("Gramera");
        UUID deLaOtra = unParametro(otra, "masa", "g", true);

        migrarHasta("75");

        assertThat(nombreDelParametro(parametro)).isEqualTo("Masa");
        assertThat(nombreDelParametro(deLaOtra)).isEqualTo("Masa");
        assertThat(calibracion(bascula)).containsEntry("n_familia", "BALANZAS");
    }

    @Test
    @DisplayName("una de temperatura con una prueba de posiciones vigente detiene la migracion; una retirada no")
    void termometriaConPosiciones() {
        UUID termometro = unaPlantillaVacia("Termometro");
        unaPruebaDePosiciones(unParametro(termometro, "Temperatura", "°C", true), true);

        assertThat(falla()).contains("1 de temperatura o humedad tienen una prueba de posiciones vigente");
    }

    @Test
    @DisplayName("una prueba de posiciones retirada en una de temperatura no detiene nada")
    void termometriaConPosicionesRetiradas() {
        UUID termometro = unaPlantillaVacia("Termometro");
        unaPruebaDePosiciones(unParametro(termometro, "Temperatura", "°C", true), false);

        migrarHasta("75");

        assertThat(calibracion(termometro)).containsEntry("n_familia", "TERMOMETRIA");
    }

    @Test
    @DisplayName("dos vigentes cuyos tipos solo difieren en mayusculas o espacios detienen la migracion: las dos"
            + " quedarian con el mismo nombre, y no se renombra nada")
    void nombresRepetidos() {
        unaPlantilla("Bascula de piso", true, "kg");
        unaPlantilla(" BASCULA DE PISO ", true, "kg");
        unaPlantilla("Termometro", true, "°C");

        assertThat(falla())
                .contains("V75: 2 plantilla(s)")
                .contains("2 plantillas vigentes quedarían con el mismo nombre que otra (los nombres de sus tipos"
                        + " solo difieren en mayúsculas o espacios)")
                .doesNotContain("UQ_plantilla_calibracion_nombre");
        assertThat(jdbcTemplate.queryForList("SELECT n_nombre_tipo_equipo FROM " + S + "tipo_equipo"
                + " WHERE lower(btrim(n_nombre_tipo_equipo)) = 'bascula de piso'", String.class))
                .containsExactlyInAnyOrder("Bascula de piso", " BASCULA DE PISO ");
    }

    @Test
    @DisplayName("una retirada con el mismo nombre que una vigente no cuenta: el indice del nombre es parcial")
    void nombreRepetidoConUnaRetirada() {
        UUID vigente = unaPlantilla("Termometro", true, "°C");
        UUID retirada = unaPlantilla("TERMOMETRO", false, "°C");

        migrarHasta("75");

        assertThat(calibracion(vigente)).containsEntry("n_nombre", "Termometro")
                .containsEntry("b_estado_activo", true);
        assertThat(calibracion(retirada)).containsEntry("n_nombre", "TERMOMETRO")
                .containsEntry("b_estado_activo", false);
    }

    @Test
    @DisplayName("todos los problemas a la vez se cuentan por separado, y el total es su suma")
    void todosALaVez() {
        unaPlantilla("Monitor", true, "mmHg");
        unaPlantilla("Bascula doble", true, "kg", "g");
        UUID bascula = unaPlantillaVacia("Bascula");
        unParametro(bascula, "Peso", "kg", true);
        UUID termometro = unaPlantillaVacia("Termometro");
        unaPruebaDePosiciones(unParametro(termometro, "Temperatura", "°C", true), true);

        assertThat(falla())
                .contains("V75: 4 plantilla(s)")
                .contains("1 mezclan").contains("1 de masa tienen más de un")
                .contains("1 de masa tienen un único").contains("1 de temperatura o humedad")
                .contains("0 plantillas vigentes quedarían con el mismo nombre");
    }

    @Test
    @DisplayName("una retirada nunca detiene: una que mezclaba masa y temperatura queda retirada, de balanzas y sin"
            + " tipo")
    void retiradaMezcladaNoDetiene() {
        UUID vieja = unaPlantilla("Incubadora vieja", false, "kg", "°C", "mmHg");

        migrarHasta("75");

        assertThat(calibracion(vieja)).containsEntry("n_familia", "BALANZAS").containsEntry("b_estado_activo", false);
        assertThat(tiposDe(vieja)).isEmpty();
    }

    @Test
    @DisplayName("una plantilla sin ningun parametro queda retirada, de termometria y sin tipo")
    void sinParametrosQuedaRetirada() {
        UUID vacia = unaPlantillaVacia("Plantilla vacia");

        migrarHasta("75");

        assertThat(calibracion(vacia)).containsEntry("n_familia", "TERMOMETRIA")
                .containsEntry("b_estado_activo", false);
        assertThat(tiposDe(vacia)).isEmpty();
    }

    @Test
    @DisplayName("una vigente de temperatura con un parametro de masa retirado es de termometria: solo cuenta lo"
            + " vigente")
    void vigenteConMasaRetirada() {
        UUID termometro = unaPlantillaVacia("Termometro");
        unParametro(termometro, "Peso viejo", "kg", false);
        unParametro(termometro, "Temperatura", "°C", true);

        migrarHasta("75");

        assertThat(calibracion(termometro)).containsEntry("n_familia", "TERMOMETRIA")
                .containsEntry("b_estado_activo", true);
        assertThat(tiposDe(termometro)).containsExactly(termometro);
    }
}

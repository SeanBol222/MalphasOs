package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Comprueba `V64` (2026-12-03): el código interno que escribía el cliente pasa a la placa de inventario
 * —la ocupa si no hay, se queda uno si son iguales, se unen con « · » si son distintos—, la columna se va,
 * y el código interno, que es el prefijo del identificador, no se repite.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ClientEquipmentInternalCodeMigrationTest {

    private static final String ESQUEMA = "prueba_v64";

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID modelo;
    private UUID area;
    private int series;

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
    void unaCadenaEnV63() {
        migrarHasta("63");
        String s = ESQUEMA + ".";
        UUID tipo = UUID.randomUUID();
        UUID marca = UUID.randomUUID();
        UUID equipo = UUID.randomUUID();
        UUID fabricante = UUID.randomUUID();
        modelo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + s + "tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo,"
                + " t_definicion_tecnica, t_recomendaciones_cuidado, t_tecnologia_predominante,"
                + " m_valor_unitario_mantenimiento) VALUES (?, 'Balanza', 'd', 'r', 'ELECTRONICA', 0)", tipo);
        jdbcTemplate.update("INSERT INTO " + s + "marca (k_id_marca, n_nombre_marca) VALUES (?, 'Ohaus')", marca);
        jdbcTemplate.update("INSERT INTO " + s + "equipo (k_id_equipo, k_id_tipo_equipo, k_id_marca)"
                + " VALUES (?, ?, ?)", equipo, tipo, marca);
        jdbcTemplate.update("INSERT INTO " + s + "fabricante (k_id_fabricante, n_nombre_fabricante)"
                + " VALUES (?, 'Ohaus Corp')", fabricante);
        jdbcTemplate.update("INSERT INTO " + s + "modelo (k_id_modelo, k_id_fabricante, k_id_equipo,"
                + " n_nombre_modelo) VALUES (?, ?, ?, 'PA-214')", modelo, fabricante, equipo);

        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + s + "cliente (k_id_cliente, k_documento, n_tipo_identificacion,"
                + " n_razon_social, n_sigla) VALUES (?, '900111', 'NIT_juridico', 'Hospital', 'HOS')", cliente);
        UUID ciudad = jdbcTemplate.queryForObject("SELECT k_id_ciudad FROM " + s + "ciudad LIMIT 1", UUID.class);
        UUID sede = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + s + "sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero,"
                + " k_id_cliente, k_id_ciudad) VALUES (?, 'Norte', '1', '2', '3', ?, ?)", sede, cliente, ciudad);
        area = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + s + "area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede)"
                + " VALUES (?, 'Laboratorio', ?)", area, sede);
        // El disparador que numera la hoja de vida (V20) busca el cliente en el esquema por defecto, no en
        // este: aquí el número se pone a mano.
        jdbcTemplate.execute("ALTER TABLE " + s + "equipo_cliente DISABLE TRIGGER USER");
    }

    private UUID unEquipo(String placa, String codigo) {
        return unEquipo(UUID.randomUUID(), placa, codigo);
    }

    private UUID unEquipo(UUID id, String placa, String codigo) {
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo,"
                + " k_id_area_servicio, n_no_inventario, n_codigo_interno, n_numero_hoja_vida)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, "SN-" + ++series, modelo, area, placa, codigo, "HV-HOS-" + series);
        return id;
    }

    private String placaDe(UUID equipo) {
        return jdbcTemplate.queryForObject("SELECT n_no_inventario FROM " + ESQUEMA + ".equipo_cliente"
                + " WHERE k_id_equipo_cliente = ?", String.class, equipo);
    }

    @Test
    @DisplayName("el código del cliente pasa a la placa: la ocupa, se queda uno, o se unen con « · »")
    void elCodigoPasaALaPlaca() {
        UUID sinPlaca = unEquipo(null, "LAB1");
        UUID placaEnBlanco = unEquipo("  ", " LAB2 ");
        UUID iguales = unEquipo("BS13", "BS13");
        UUID distintos = unEquipo("AF 07515", "LAB27");
        UUID sinCodigo = unEquipo("AF 1", null);
        UUID codigoEnBlanco = unEquipo("AF 2", "  ");
        UUID sinNada = unEquipo(null, null);

        migrarHasta("64");

        assertThat(placaDe(sinPlaca)).isEqualTo("LAB1");
        assertThat(placaDe(placaEnBlanco)).isEqualTo("LAB2");
        assertThat(placaDe(iguales)).isEqualTo("BS13");
        assertThat(placaDe(distintos)).isEqualTo("AF 07515 · LAB27");
        assertThat(placaDe(sinCodigo)).isEqualTo("AF 1");
        assertThat(placaDe(codigoEnBlanco)).isEqualTo("AF 2");
        assertThat(placaDe(sinNada)).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM information_schema.columns"
                + " WHERE table_schema = ? AND table_name = 'equipo_cliente' AND column_name = 'n_codigo_interno'",
                Integer.class, ESQUEMA)).isZero();
    }

    @Test
    @DisplayName("dos equipos no comparten código interno, ni con uno retirado")
    void codigoUnico() {
        migrarHasta("64");
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo,"
                + " k_id_area_servicio, b_estado_activo, n_numero_hoja_vida) VALUES (?, 'SN-A', ?, ?, false, 'HV-A')",
                UUID.fromString("2f2de2a0-0000-4000-8000-000000000001"), modelo, area);

        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".equipo_cliente"
                + " (k_id_equipo_cliente, k_serie, k_id_modelo, k_id_area_servicio, n_numero_hoja_vida)"
                + " VALUES (?, 'SN-B', ?, ?, 'HV-B')",
                UUID.fromString("2f2de2b9-0000-4000-8000-000000000002"), modelo, area))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("UQ_equipo_cliente_codigo");
    }
}

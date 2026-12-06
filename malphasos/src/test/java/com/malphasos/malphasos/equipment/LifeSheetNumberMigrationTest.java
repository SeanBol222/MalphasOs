package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.util.List;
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
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Comprueba `V68` (2026-12-06): el número de la hoja de vida cambia su consecutivo por el UID del equipo, con la
 * sigla que ya tenía, en el equipo y en los documentos congelados de sus reportes cerrados y de sus órdenes
 * ejecutadas; y el contador del cliente desaparece.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class LifeSheetNumberMigrationTest {

    private static final String ESQUEMA = "prueba_v68";
    private static final String S = ESQUEMA + ".";

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID modelo;
    private UUID sede;
    private UUID area;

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
    void unaCadenaEnV67() {
        migrarHasta("67");
        UUID tipo = UUID.randomUUID();
        UUID marca = UUID.randomUUID();
        UUID equipo = UUID.randomUUID();
        UUID fabricante = UUID.randomUUID();
        modelo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo,"
                + " t_definicion_tecnica, t_recomendaciones_cuidado, t_tecnologia_predominante)"
                + " VALUES (?, 'Balanza', 'd', 'r', 'ELECTRONICA')", tipo);
        jdbcTemplate.update("INSERT INTO " + S + "marca (k_id_marca, n_nombre_marca) VALUES (?, 'Ohaus')", marca);
        jdbcTemplate.update("INSERT INTO " + S + "equipo (k_id_equipo, k_id_tipo_equipo, k_id_marca)"
                + " VALUES (?, ?, ?)", equipo, tipo, marca);
        jdbcTemplate.update("INSERT INTO " + S + "fabricante (k_id_fabricante, n_nombre_fabricante)"
                + " VALUES (?, 'Ohaus Corp')", fabricante);
        jdbcTemplate.update("INSERT INTO " + S + "modelo (k_id_modelo, k_id_fabricante, k_id_equipo,"
                + " n_nombre_modelo) VALUES (?, ?, ?, 'PA-214')", modelo, fabricante, equipo);

        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "cliente (k_id_cliente, k_documento, n_tipo_identificacion,"
                + " n_razon_social, n_sigla) VALUES (?, '900111', 'NIT_juridico', 'Hospital', 'HOS')", cliente);
        UUID ciudad = jdbcTemplate.queryForObject("SELECT k_id_ciudad FROM " + S + "ciudad LIMIT 1", UUID.class);
        sede = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero,"
                + " k_id_cliente, k_id_ciudad) VALUES (?, 'Norte', '1', '2', '3', ?, ?)", sede, cliente, ciudad);
        area = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede)"
                + " VALUES (?, 'Laboratorio', ?)", area, sede);
        // El disparador de V20 busca el cliente en el esquema por defecto, no en este: el número va a mano.
        jdbcTemplate.execute("ALTER TABLE " + S + "equipo_cliente DISABLE TRIGGER USER");
    }

    private UUID unEquipo(String id, String numero) {
        UUID equipo = UUID.fromString(id);
        jdbcTemplate.update("INSERT INTO " + S + "equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo,"
                + " k_id_area_servicio, n_numero_hoja_vida) VALUES (?, ?, ?, ?, ?)",
                equipo, "SN-" + numero, modelo, area, numero);
        return equipo;
    }

    private String numeroDe(UUID equipo) {
        return jdbcTemplate.queryForObject("SELECT n_numero_hoja_vida FROM " + S + "equipo_cliente"
                + " WHERE k_id_equipo_cliente = ?", String.class, equipo);
    }

    @Test
    @DisplayName("el consecutivo cambia por el UID, y la sigla queda la que el número ya tenía")
    void renumeraConSuSigla() {
        UUID uno = unEquipo("dfbaec66-302d-404e-ab33-d96e7ce951de", "HV-HOS-0001");
        // Un número de cuando el cliente tenía otra sigla: no cambia por la de hoy.
        UUID conSiglaVieja = unEquipo("1f1f55aa-0000-4000-8000-000000000001", "HV-HOV-0002");
        UUID pasadoDeMil = unEquipo("abc12300-0000-4000-8000-000000000002", "HV-HOS-10234");

        migrarHasta("68");

        assertThat(numeroDe(uno)).isEqualTo("HV-HOS-DFBAEC");
        assertThat(numeroDe(conSiglaVieja)).isEqualTo("HV-HOV-1F1F55");
        assertThat(numeroDe(pasadoDeMil)).isEqualTo("HV-HOS-ABC123");
    }

    @Test
    @DisplayName("los documentos congelados del reporte y de la orden llevan el número nuevo, en el mismo orden")
    void reescribeLosCongelados() {
        UUID primero = unEquipo("dfbaec66-302d-404e-ab33-d96e7ce951de", "HV-HOS-0001");
        UUID segundo = unEquipo("1f1f55aa-0000-4000-8000-000000000001", "HV-HOS-0002");
        UUID orden = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "orden_trabajo (k_id_orden_trabajo, k_id_sede, f_fecha_mantenimiento,"
                + " n_periodicidad, t_tipo_servicio, t_estado_ejecucion, t_documento)"
                + " VALUES (?, ?, DATE '2026-01-10', 'ANUAL', 'PREVENTIVO', 'EJECUTADA', ?::jsonb)",
                orden, sede, """
                        {"numero": "4F2A9C", "equipos": [
                          {"id": "%s", "serie": "B", "numeroHojaVida": "HV-HOS-0002"},
                          {"id": "%s", "serie": "A", "numeroHojaVida": "HV-HOS-0001"}]}
                        """.formatted(segundo, primero));
        UUID reporte = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo,"
                + " k_id_equipo_cliente, t_estado_reporte, t_resultado, f_finalizado, t_documento)"
                + " VALUES (?, ?, ?, 'FINALIZADO', 'OPERATIVO', TIMESTAMP '2026-01-10 09:00', ?::jsonb)",
                reporte, orden, primero, "{\"equipo\": {\"serie\": \"A\", \"numeroHojaVida\": \"HV-HOS-0001\"}}");

        migrarHasta("68");

        assertThat(jdbcTemplate.queryForObject("SELECT t_documento -> 'equipo' ->> 'numeroHojaVida' FROM " + S
                + "reporte_servicio WHERE k_id_reporte_servicio = ?", String.class, reporte))
                .isEqualTo("HV-HOS-DFBAEC");
        // El resto del documento no se toca.
        assertThat(jdbcTemplate.queryForObject("SELECT t_documento -> 'equipo' ->> 'serie' FROM " + S
                + "reporte_servicio WHERE k_id_reporte_servicio = ?", String.class, reporte)).isEqualTo("A");

        List<String> numeros = jdbcTemplate.queryForList("SELECT e ->> 'numeroHojaVida' FROM " + S + "orden_trabajo o,"
                + " jsonb_array_elements(o.t_documento -> 'equipos') WITH ORDINALITY AS x(e, i)"
                + " WHERE o.k_id_orden_trabajo = ? ORDER BY i", String.class, orden);
        assertThat(numeros).containsExactly("HV-HOS-1F1F55", "HV-HOS-DFBAEC");
        assertThat(jdbcTemplate.queryForObject("SELECT t_documento ->> 'numero' FROM " + S
                + "orden_trabajo WHERE k_id_orden_trabajo = ?", String.class, orden)).isEqualTo("4F2A9C");
    }

    @Test
    @DisplayName("el contador del cliente desaparece")
    void quitaElContador() {
        migrarHasta("68");

        Integer columnas = jdbcTemplate.queryForObject("SELECT count(*) FROM information_schema.columns"
                + " WHERE table_schema = ? AND table_name = 'cliente' AND column_name = 'i_consecutivo_hoja_vida'",
                Integer.class, ESQUEMA);
        assertThat(columnas).isZero();
    }

    @Test
    @DisplayName("un número con otra forma detiene la migración y dice cuál, sin tocar nada")
    void unNumeroRaroLaDetiene() {
        unEquipo("dfbaec66-302d-404e-ab33-d96e7ce951de", "HV-HOS-0001");
        unEquipo("1f1f55aa-0000-4000-8000-000000000001", "OTRA-COSA");

        assertThatThrownBy(() -> migrarHasta("68")).hasStackTraceContaining("OTRA-COSA");
    }
}

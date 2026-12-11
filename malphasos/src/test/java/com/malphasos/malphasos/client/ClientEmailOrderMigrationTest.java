package com.malphasos.malphasos.client;

import static org.assertj.core.api.Assertions.assertThat;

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
 * Comprueba el relleno de `V72` (2026-12-11): cada correo de un cliente recibe la posición que tiene en el
 * informe cerrado más reciente de ese cliente, que es el orden en que ya se imprime; lo que ese informe no trae
 * va detrás, por el orden físico de la fila. Y los documentos congelados no se tocan.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ClientEmailOrderMigrationTest {

    private static final String ESQUEMA = "prueba_v72";
    private static final String S = ESQUEMA + ".";

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID modelo;
    private UUID ciudad;
    private int clientes;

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
    void unCatalogoEnV71() {
        migrarHasta("71");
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
        ciudad = jdbcTemplate.queryForObject("SELECT k_id_ciudad FROM " + S + "ciudad LIMIT 1", UUID.class);
        // Los disparadores de V19 y V20 buscan en el esquema por defecto, no en este: sigla y número van a mano.
        jdbcTemplate.execute("ALTER TABLE " + S + "cliente DISABLE TRIGGER USER");
        jdbcTemplate.execute("ALTER TABLE " + S + "equipo_cliente DISABLE TRIGGER USER");
    }

    /** Un cliente con una sede, un área y un equipo; devuelve el cliente y el equipo. */
    private UUID[] unCliente() {
        clientes++;
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "cliente (k_id_cliente, k_documento, n_tipo_identificacion,"
                + " n_razon_social, n_sigla) VALUES (?, ?, 'NIT_juridico', ?, ?)",
                cliente, "90011" + clientes, "Hospital " + clientes, "HO" + (char) ('A' + clientes));
        UUID sede = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero,"
                + " k_id_cliente, k_id_ciudad) VALUES (?, 'Norte', '1', '2', '3', ?, ?)", sede, cliente, ciudad);
        UUID area = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede)"
                + " VALUES (?, 'Laboratorio', ?)", area, sede);
        UUID equipo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo,"
                + " k_id_area_servicio, n_numero_hoja_vida) VALUES (?, ?, ?, ?, ?)",
                equipo, "SN-" + clientes, modelo, area, "HV-HOS-" + clientes);

        return new UUID[] {cliente, sede, equipo};
    }

    private UUID unCorreo(UUID cliente, String correo, boolean activo) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "correo_cliente (k_id_correo_cliente, n_correo_cliente,"
                + " k_id_cliente, b_estado_activo) VALUES (?, ?, ?, ?)", id, correo, cliente, activo);
        return id;
    }

    /** Un informe cerrado de ese cliente, cerrado a esa hora, con lo que su documento congeló. */
    private UUID unInformeCerrado(UUID[] cliente, String finalizado, String clienteDelDocumento) {
        UUID orden = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "orden_trabajo (k_id_orden_trabajo, k_id_sede, f_fecha_mantenimiento,"
                + " n_periodicidad, t_tipo_servicio, t_estado_ejecucion, t_documento)"
                + " VALUES (?, ?, DATE '2026-01-10', 'ANUAL', 'PREVENTIVO', 'EJECUTADA', ?::jsonb)",
                orden, cliente[1], "{\"numero\": \"4F2A9C\", \"equipos\": []}");
        UUID reporte = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo,"
                + " k_id_equipo_cliente, t_estado_reporte, t_resultado, f_finalizado, t_documento)"
                + " VALUES (?, ?, ?, 'FINALIZADO', 'OPERATIVO', ?::timestamp, ?::jsonb)",
                reporte, orden, cliente[2], finalizado, "{\"cliente\": " + clienteDelDocumento + "}");
        return reporte;
    }

    private List<String> correosPorPosicion(UUID cliente) {
        return jdbcTemplate.queryForList("SELECT n_correo_cliente FROM " + S + "correo_cliente"
                + " WHERE k_id_cliente = ? ORDER BY i_orden", String.class, cliente);
    }

    private List<Integer> posiciones(UUID cliente) {
        return jdbcTemplate.queryForList("SELECT i_orden FROM " + S + "correo_cliente"
                + " WHERE k_id_cliente = ? ORDER BY i_orden", Integer.class, cliente);
    }

    @Test
    @DisplayName("manda el orden del informe cerrado más reciente, y lo que no trae va detrás por orden físico")
    void mandaElInformeMasReciente() {
        UUID[] cliente = unCliente();
        // Orden físico: a, b, c, d. El informe más reciente imprime c y a; uno más viejo, otro orden.
        unCorreo(cliente[0], "a@hospital.co", true);
        unCorreo(cliente[0], "b@hospital.co", true);
        unCorreo(cliente[0], "c@hospital.co", true);
        unCorreo(cliente[0], "d@hospital.co", true);
        unInformeCerrado(cliente, "2026-01-05 09:00", "{\"correos\": [\"b@hospital.co\", \"a@hospital.co\"]}");
        unInformeCerrado(cliente, "2026-03-05 09:00", "{\"correos\": [\"c@hospital.co\", \"a@hospital.co\"]}");

        migrarHasta("72");

        assertThat(correosPorPosicion(cliente[0]))
                .containsExactly("c@hospital.co", "a@hospital.co", "b@hospital.co", "d@hospital.co");
        assertThat(posiciones(cliente[0])).containsExactly(1, 2, 3, 4);
    }

    @Test
    @DisplayName("un cliente sin informes queda en el orden físico de sus filas, y los retirados también tienen sitio")
    void sinInformesPorOrdenFisico() {
        UUID[] cliente = unCliente();
        unCorreo(cliente[0], "z@hospital.co", true);
        unCorreo(cliente[0], "retirado@hospital.co", false);
        unCorreo(cliente[0], "m@hospital.co", true);

        migrarHasta("72");

        assertThat(correosPorPosicion(cliente[0]))
                .containsExactly("z@hospital.co", "retirado@hospital.co", "m@hospital.co");
        assertThat(posiciones(cliente[0])).containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("un documento sin la lista de correos, o con un null, no tumba el arranque y cede al siguiente")
    void documentoSinCorreosNoTumbaElArranque() {
        UUID[] cliente = unCliente();
        unCorreo(cliente[0], "a@hospital.co", true);
        unCorreo(cliente[0], "b@hospital.co", true);
        unInformeCerrado(cliente, "2026-01-05 09:00", "{\"correos\": [\"b@hospital.co\", \"a@hospital.co\"]}");
        // Los dos más recientes no traen una lista: no cuentan, y manda el anterior.
        unInformeCerrado(cliente, "2026-02-05 09:00", "{\"correos\": null}");
        unInformeCerrado(cliente, "2026-03-05 09:00", "{}");

        migrarHasta("72");

        assertThat(correosPorPosicion(cliente[0])).containsExactly("b@hospital.co", "a@hospital.co");
    }

    @Test
    @DisplayName("cada cliente se ordena con sus propios informes, no con los de otro")
    void cadaClienteConLosSuyos() {
        UUID[] uno = unCliente();
        UUID[] otro = unCliente();
        unCorreo(uno[0], "a@uno.co", true);
        unCorreo(uno[0], "b@uno.co", true);
        unCorreo(otro[0], "a@otro.co", true);
        unCorreo(otro[0], "b@otro.co", true);
        unInformeCerrado(uno, "2026-01-05 09:00", "{\"correos\": [\"b@uno.co\", \"a@uno.co\"]}");

        migrarHasta("72");

        assertThat(correosPorPosicion(uno[0])).containsExactly("b@uno.co", "a@uno.co");
        assertThat(correosPorPosicion(otro[0])).containsExactly("a@otro.co", "b@otro.co");
    }

    @Test
    @DisplayName("el documento congelado no se reescribe: sigue diciendo todos los correos de ese día")
    void elCongeladoNoSeToca() {
        UUID[] cliente = unCliente();
        unCorreo(cliente[0], "a@hospital.co", true);
        String congelado = "{\"correos\": [\"a@hospital.co\", \"x@viejo.co\", \"y@viejo.co\"]}";
        UUID informe = unInformeCerrado(cliente, "2026-01-05 09:00", congelado);
        String antes = jdbcTemplate.queryForObject("SELECT t_documento::text FROM " + S + "reporte_servicio"
                + " WHERE k_id_reporte_servicio = ?", String.class, informe);

        migrarHasta("72");

        assertThat(jdbcTemplate.queryForObject("SELECT t_documento::text FROM " + S + "reporte_servicio"
                + " WHERE k_id_reporte_servicio = ?", String.class, informe)).isEqualTo(antes);
        assertThat(posiciones(cliente[0])).containsExactly(1);
    }
}

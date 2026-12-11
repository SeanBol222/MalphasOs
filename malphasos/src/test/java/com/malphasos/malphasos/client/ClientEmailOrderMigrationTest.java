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
 * informe cerrado más reciente de ese cliente que congeló algún correo, que es el orden en que ya se imprime; lo
 * que ese informe no trae va detrás, por la transacción que escribió la fila (xmin) y, para desempatar, por su
 * sitio físico (ctid). Y los documentos congelados no se tocan.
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
    @DisplayName("un correo nuevo que ocupa el hueco de una fila vieja no se adelanta a los anteriores (V72)")
    void unaFilaNuevaEnUnHuecoViejoNoSeAdelanta() {
        UUID[] cliente = unCliente();
        UUID relleno = unCorreo(cliente[0], "relleno@hospital.co", true);
        unCorreo(cliente[0], "antiguo@hospital.co", true);
        // El hueco se abre con un DELETE y no retirando un correo, aunque la aplicación nunca borra: retirar es un
        // UPDATE de una columna sin índice, que PostgreSQL hace HOT en una página con sitio, y el sitio de la fila
        // vieja se queda como redirección a la nueva, no libre. En producción el hueco aparece cuando la página
        // está llena y la versión nueva va a otra; aquí basta con que exista. Cada sentencia es su propia
        // transacción —el JdbcTemplate no abre ninguna—, que es lo que deja correr el VACUUM.
        jdbcTemplate.update("DELETE FROM " + S + "correo_cliente WHERE k_id_correo_cliente = ?", relleno);
        jdbcTemplate.execute("VACUUM (INDEX_CLEANUP ON) " + S + "correo_cliente");
        unCorreo(cliente[0], "nuevo@hospital.co", true);
        // Sin esto la prueba no prueba nada: si el nuevo no hubiera quedado delante por sitio físico, ctid y xmin
        // darían el mismo orden.
        assertThat(jdbcTemplate.queryForObject("SELECT (SELECT ctid FROM " + S + "correo_cliente"
                + " WHERE n_correo_cliente = 'nuevo@hospital.co') < (SELECT ctid FROM " + S + "correo_cliente"
                + " WHERE n_correo_cliente = 'antiguo@hospital.co')", Boolean.class))
                .as("el correo nuevo ocupa un sitio físico anterior al del antiguo")
                .isTrue();

        migrarHasta("72");

        assertThat(correosPorPosicion(cliente[0])).containsExactly("antiguo@hospital.co", "nuevo@hospital.co");
    }

    @Test
    @DisplayName("un informe que congeló la lista de correos vacía no decide el orden, y cede al anterior (V72)")
    void unaListaVaciaNoDecide() {
        UUID[] cliente = unCliente();
        unCorreo(cliente[0], "a@hospital.co", true);
        unCorreo(cliente[0], "b@hospital.co", true);
        unInformeCerrado(cliente, "2026-01-05 09:00", clienteCongelado("b@hospital.co", "a@hospital.co"));
        // El más reciente se cerró cuando el cliente no tenía correos: no dice ningún orden.
        unInformeCerrado(cliente, "2026-03-05 09:00", clienteCongelado());

        migrarHasta("72");

        assertThat(correosPorPosicion(cliente[0])).containsExactly("b@hospital.co", "a@hospital.co");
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

    /** Otra sede del mismo cliente, con su área y su equipo: los informes de un cliente vienen de varias. */
    private UUID[] otraSede(UUID[] cliente, String nombre) {
        clientes++;
        UUID sede = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero,"
                + " k_id_cliente, k_id_ciudad) VALUES (?, ?, '4', '5', '6', ?, ?)", sede, nombre, cliente[0], ciudad);
        UUID area = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede)"
                + " VALUES (?, 'Urgencias', ?)", area, sede);
        UUID equipo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo,"
                + " k_id_area_servicio, n_numero_hoja_vida) VALUES (?, ?, ?, ?, ?)",
                equipo, "SN-" + clientes, modelo, area, "HV-HOS-" + clientes);

        return new UUID[] {cliente[0], sede, equipo};
    }

    /** Un borrador abierto despues del ultimo cierre: no tiene documento (CHK_reporte_servicio_documento). */
    private void unBorrador(UUID[] cliente) {
        UUID orden = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "orden_trabajo (k_id_orden_trabajo, k_id_sede, f_fecha_mantenimiento,"
                + " n_periodicidad, t_tipo_servicio, t_estado_ejecucion)"
                + " VALUES (?, ?, DATE '2026-12-01', 'ANUAL', 'PREVENTIVO', 'EN_EJECUCION')", orden, cliente[1]);
        jdbcTemplate.update("INSERT INTO " + S + "reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo,"
                + " k_id_equipo_cliente, t_estado_reporte) VALUES (?, ?, ?, 'BORRADOR')",
                UUID.randomUUID(), orden, cliente[2]);
    }

    /** El bloque cliente de un documento congelado, con las claves que de verdad lleva y esos correos. */
    private static String clienteCongelado(String... correos) {
        return "{\"nombre\": \"Hospital\", \"documento\": \"900\", \"sede\": \"Norte\", \"telefonos\": [\"601\"],"
                + " \"responsables\": [], \"correos\": [" + String.join(", ", java.util.Arrays.stream(correos)
                        .map(c -> "\"" + c + "\"").toList()) + "]}";
    }

    private List<String> primerosDosVigentes(UUID cliente) {
        return jdbcTemplate.queryForList("SELECT n_correo_cliente FROM " + S + "correo_cliente"
                + " WHERE k_id_cliente = ? AND b_estado_activo ORDER BY i_orden LIMIT 2", String.class, cliente);
    }

    @Test
    @DisplayName("datos como los de desarrollo: diez correos en varias sedes, un cliente sin informes y uno cuyo"
            + " informe mas reciente no trae la lista (V72)")
    void datosComoLosDeDesarrollo() {
        // Diez correos escritos c01..c10; c04 se retiro antes del ultimo cierre y c10 se registro despues.
        UUID[] diez = unCliente();
        for (int i = 1; i <= 10; i++) {
            unCorreo(diez[0], String.format("c%02d@hospital.co", i), i != 4);
        }
        UUID[] diezSur = otraSede(diez, "Sur");
        // Un informe viejo con todos en el orden de las filas, uno de la otra sede —el mas reciente— con otro
        // orden, y un borrador posterior, que no tiene documento.
        unInformeCerrado(diez, "2025-06-01 08:00", clienteCongelado("c01@hospital.co", "c02@hospital.co",
                "c03@hospital.co", "c04@hospital.co", "c05@hospital.co", "c06@hospital.co", "c07@hospital.co",
                "c08@hospital.co", "c09@hospital.co"));
        unInformeCerrado(diezSur, "2026-11-20 16:30", clienteCongelado("c07@hospital.co", "c01@hospital.co",
                "c09@hospital.co", "c02@hospital.co", "c03@hospital.co", "c05@hospital.co", "c06@hospital.co",
                "c08@hospital.co"));
        unBorrador(diez);

        // Sin informes: solo un borrador. Manda el orden de las filas, retirado incluido.
        UUID[] sinInformes = unCliente();
        unCorreo(sinInformes[0], "uno@clinica.co", true);
        unCorreo(sinInformes[0], "viejo@clinica.co", false);
        unCorreo(sinInformes[0], "dos@clinica.co", true);
        unBorrador(sinInformes);

        // El informe mas reciente no trae la lista —un documento sin cliente y otro sin la clave—: cede al
        // anterior, que si la trae.
        UUID[] sinClave = unCliente();
        unCorreo(sinClave[0], "a@ips.co", true);
        unCorreo(sinClave[0], "b@ips.co", true);
        unCorreo(sinClave[0], "c@ips.co", true);
        unInformeCerrado(sinClave, "2026-02-01 10:00", clienteCongelado("c@ips.co", "b@ips.co", "a@ips.co"));
        unInformeCerrado(sinClave, "2026-05-01 10:00", "{\"nombre\": \"IPS\", \"telefonos\": []}");
        unInformeCerrado(sinClave, "2026-06-01 10:00", "null");

        migrarHasta("72");

        assertThat(correosPorPosicion(diez[0])).containsExactly("c07@hospital.co", "c01@hospital.co",
                "c09@hospital.co", "c02@hospital.co", "c03@hospital.co", "c05@hospital.co", "c06@hospital.co",
                "c08@hospital.co", "c04@hospital.co", "c10@hospital.co");
        assertThat(posiciones(diez[0])).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(primerosDosVigentes(diez[0])).containsExactly("c07@hospital.co", "c01@hospital.co");

        assertThat(correosPorPosicion(sinInformes[0]))
                .containsExactly("uno@clinica.co", "viejo@clinica.co", "dos@clinica.co");
        assertThat(primerosDosVigentes(sinInformes[0])).containsExactly("uno@clinica.co", "dos@clinica.co");

        assertThat(correosPorPosicion(sinClave[0])).containsExactly("c@ips.co", "b@ips.co", "a@ips.co");
        assertThat(primerosDosVigentes(sinClave[0])).containsExactly("c@ips.co", "b@ips.co");
    }

    @Test
    @DisplayName("un correo que el informe congelo dos veces toma su primera posicion, y nadie comparte numero (V72)")
    void correoRepetidoEnElCongelado() {
        UUID[] cliente = unCliente();
        unCorreo(cliente[0], "a@hospital.co", true);
        unCorreo(cliente[0], "b@hospital.co", true);
        // Repetido al principio: sin quedarse con su primera posicion, a recibiria la 3 y quedaria un hueco.
        unInformeCerrado(cliente, "2026-01-05 09:00", clienteCongelado("b@hospital.co", "b@hospital.co",
                "a@hospital.co"));

        migrarHasta("72");

        assertThat(correosPorPosicion(cliente[0])).containsExactly("b@hospital.co", "a@hospital.co");
        assertThat(posiciones(cliente[0])).containsExactly(1, 2);
    }

    @Test
    @DisplayName("un correo compartido por dos clientes se ordena con los informes de cada uno, no con los del otro (V72)")
    void correoCompartidoEntreClientes() {
        // Dos clinicas del mismo grupo con el mismo correo de facturacion: solo una tiene informes.
        UUID[] conInformes = unCliente();
        UUID[] sinInformes = unCliente();
        unCorreo(conInformes[0], "propio@uno.co", true);
        unCorreo(conInformes[0], "facturacion@grupo.co", true);
        unCorreo(sinInformes[0], "propio@otro.co", true);
        unCorreo(sinInformes[0], "facturacion@grupo.co", true);
        unInformeCerrado(conInformes, "2026-01-05 09:00", clienteCongelado("facturacion@grupo.co", "propio@uno.co"));

        migrarHasta("72");

        assertThat(correosPorPosicion(conInformes[0])).containsExactly("facturacion@grupo.co", "propio@uno.co");
        assertThat(correosPorPosicion(sinInformes[0])).containsExactly("propio@otro.co", "facturacion@grupo.co");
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

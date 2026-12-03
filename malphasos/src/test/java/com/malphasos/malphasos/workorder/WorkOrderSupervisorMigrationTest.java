package com.malphasos.malphasos.workorder;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
 * Comprueba cómo `V63` rellena el supervisor de las órdenes que ya había (2026-12-03): la aprobada, el que la
 * aprobó; la de un cliente con un solo supervisor vigente, ese; y la de un cliente con varios o con ninguno,
 * vacía.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class WorkOrderSupervisorMigrationTest {

    private static final String ESQUEMA = "prueba_v63";

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID ciudad;
    private int cedulas;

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

    private UUID unaPersona(String tipo, boolean activa) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".persona (k_identificador, k_cedula, n_primer_nombre,"
                + " n_primer_apellido, t_tipo_persona, b_estado_activo) VALUES (?, ?, 'Ana', 'Prueba', ?, ?)",
                id, String.valueOf(1000 + ++cedulas), tipo, activa);
        return id;
    }

    private void supervisa(UUID persona, UUID cliente, boolean activo) {
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".supervisor_cliente (k_identificador, k_id_cliente,"
                + " b_estado_activo) VALUES (?, ?, ?)", persona, cliente, activo);
    }

    /** Un cliente con una sede, y devuelve la sede. */
    private UUID unaSedeDeUnCliente(UUID cliente) {
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".cliente (k_id_cliente, k_documento, n_tipo_identificacion,"
                + " n_razon_social, n_sigla) VALUES (?, ?, 'NIT_juridico', 'Hospital', ?)",
                cliente, String.valueOf(9000 + ++cedulas), "HO" + (char) ('A' + cedulas));
        UUID sede = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".sede (k_id_sede, n_nombre_sede, t_calle, t_carrera,"
                + " t_numero, k_id_cliente, k_id_ciudad) VALUES (?, 'Norte', '1', '2', '3', ?, ?)", sede, cliente, ciudad);
        return sede;
    }

    private UUID unaOrden(UUID sede) {
        UUID orden = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".orden_trabajo (k_id_orden_trabajo, k_id_sede,"
                + " f_fecha_mantenimiento, n_periodicidad, t_tipo_servicio) VALUES (?, ?, ?, 'MENSUAL', 'PREVENTIVO')",
                orden, sede, LocalDate.now());
        return orden;
    }

    private UUID supervisorDe(UUID orden) {
        return jdbcTemplate.queryForObject("SELECT k_id_supervisor FROM " + ESQUEMA + ".orden_trabajo"
                + " WHERE k_id_orden_trabajo = ?", UUID.class, orden);
    }

    @Test
    @DisplayName("la aprobada toma a quien la aprobó; la de un cliente con uno, ese; con varios o ninguno, vacía")
    void rellena() {
        migrarHasta("62");
        ciudad = jdbcTemplate.queryForObject("SELECT k_id_ciudad FROM " + ESQUEMA + ".ciudad LIMIT 1", UUID.class);

        // Uno vigente: los relevados, las fichas dadas de baja y los de otro tipo no cuentan.
        UUID conUno = UUID.randomUUID();
        UUID sedeConUno = unaSedeDeUnCliente(conUno);
        UUID unico = unaPersona("SUPERVISOR", true);
        supervisa(unico, conUno, true);
        supervisa(unaPersona("SUPERVISOR", true), conUno, false);
        supervisa(unaPersona("SUPERVISOR", false), conUno, true);
        supervisa(unaPersona("ENGINEER", true), conUno, true);
        UUID ordenConUno = unaOrden(sedeConUno);

        UUID conVarios = UUID.randomUUID();
        UUID sedeConVarios = unaSedeDeUnCliente(conVarios);
        UUID primera = unaPersona("SUPERVISOR", true);
        UUID segunda = unaPersona("SUPERVISOR", true);
        supervisa(primera, conVarios, true);
        supervisa(segunda, conVarios, true);
        UUID ordenSinEscoger = unaOrden(sedeConVarios);
        UUID ordenAprobada = unaOrden(sedeConVarios);
        String huella = "a".repeat(64);
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".imagen_documento (k_huella, b_contenido, t_tipo)"
                + " VALUES (?, ?, 'image/png')", huella, new byte[] {1});
        jdbcTemplate.update("INSERT INTO " + ESQUEMA + ".aprobacion_orden (k_id_aprobacion, k_id_orden_trabajo,"
                + " k_id_supervisor, k_huella_firma, f_aprobada) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), ordenAprobada, segunda, huella, LocalDateTime.now());

        UUID sinNinguno = UUID.randomUUID();
        UUID ordenSinNinguno = unaOrden(unaSedeDeUnCliente(sinNinguno));

        migrarHasta("63");

        assertThat(supervisorDe(ordenConUno)).isEqualTo(unico);
        assertThat(supervisorDe(ordenAprobada)).isEqualTo(segunda);
        assertThat(supervisorDe(ordenSinEscoger)).isNull();
        assertThat(supervisorDe(ordenSinNinguno)).isNull();
    }
}

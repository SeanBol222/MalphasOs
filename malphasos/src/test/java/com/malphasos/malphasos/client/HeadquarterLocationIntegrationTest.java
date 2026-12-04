package com.malphasos.malphasos.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.client.application.model.HeadquarterLocation;
import com.malphasos.malphasos.client.application.ports.input.HeadquarterLocationPort;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

/**
 * Dónde está un lote de sedes (2026-12-04), contra PostgreSQL real: lo que el listado de órdenes pinta en
 * cada fila, en una consulta.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Sql(
        statements = {"DELETE FROM sede", "DELETE FROM cliente"},
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class HeadquarterLocationIntegrationTest {

    @Autowired private HeadquarterLocationPort puerto;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID ciudad;

    private String unico() {
        return String.format("%010d", Math.floorMod(System.nanoTime(), 10_000_000_000L));
    }

    private UUID unaCiudad() {
        if (ciudad == null) {
            UUID pais = UUID.randomUUID();
            ciudad = UUID.randomUUID();
            jdbcTemplate.update(
                    "INSERT INTO pais (k_id_pais, k_codigo_iso, n_nombre_pais) VALUES (?, ?, ?)",
                    pais, CodigoIsoLibre.en(jdbcTemplate), "Pais " + unico());
            jdbcTemplate.update(
                    "INSERT INTO ciudad (k_id_ciudad, n_nombre_ciudad, k_id_pais) VALUES (?, ?, ?)",
                    ciudad, "Ciudad " + unico(), pais);
        }
        return ciudad;
    }

    private UUID unCliente(String razonSocial) {
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO cliente (k_id_cliente, k_documento, n_tipo_identificacion, n_razon_social) VALUES (?, ?, 'NIT_juridico', ?)",
                cliente, unico(), razonSocial);
        return cliente;
    }

    private UUID unaSede(UUID cliente, String nombre, boolean abierta) {
        UUID sede = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero, k_id_cliente, k_id_ciudad, b_estado_activo)
                VALUES (?, ?, '10', '20', '30', ?, ?, ?)
                """,
                sede, nombre, cliente, unaCiudad(), abierta);
        return sede;
    }

    @Test
    @DisplayName("cada sede pedida con su nombre y el de su cliente; las cerradas tambien, y las no pedidas no")
    void sedesConSuCliente() {
        UUID norte = unCliente("Clinica del Norte");
        UUID sur = unCliente("Hospital del Sur");
        UUID principal = unaSede(norte, "Sede principal", true);
        UUID torre = unaSede(norte, "Antigua torre", false);
        UUID urgencias = unaSede(sur, "Urgencias", true);
        unaSede(sur, "No pedida", true);

        Map<UUID, HeadquarterLocation> sedes = puerto.locate(List.of(principal, torre, urgencias, UUID.randomUUID()));

        // Una orden vieja de una sede que cerró sigue diciendo dónde se hizo; la que no existe no aparece.
        assertThat(sedes).containsOnlyKeys(principal, torre, urgencias);
        assertThat(sedes.get(principal)).isEqualTo(
                new HeadquarterLocation(principal, "Sede principal", norte, "Clinica del Norte"));
        assertThat(sedes.get(torre).sede()).isEqualTo("Antigua torre");
        assertThat(sedes.get(urgencias)).isEqualTo(
                new HeadquarterLocation(urgencias, "Urgencias", sur, "Hospital del Sur"));
    }

    @Test
    @DisplayName("sin sedes no se pregunta a la base")
    void sinSedes() {
        assertThat(puerto.locate(List.of())).isEmpty();
        assertThat(puerto.locate(null)).isEmpty();
    }
}

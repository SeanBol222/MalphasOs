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
 * Comprueba `V76` (2026-12-17) sobre filas que ya estaban: cada teléfono de un cliente recibe su posición por la
 * transacción que escribió la fila (xmin), también los retirados, numerada aparte en cada cliente; y ningún
 * contacto, teléfono ni correo, queda escogido para los documentos. Corre en un esquema propio, migrado hasta
 * `V75` y después hasta `V76`, para no tocar la base que comparten las demás pruebas.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ClientDocumentContactsMigrationTest {

    private static final String ESQUEMA = "prueba_v76";
    private static final String S = ESQUEMA + ".";

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbcTemplate;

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
    void enV75() {
        migrarHasta("75");
        // El disparador de V19 busca en el esquema por defecto, no en este: la sigla va a mano.
        jdbcTemplate.execute("ALTER TABLE " + S + "cliente DISABLE TRIGGER USER");
    }

    private UUID unCliente() {
        clientes++;
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "cliente (k_id_cliente, k_documento, n_tipo_identificacion,"
                + " n_razon_social, n_sigla) VALUES (?, ?, 'NIT_juridico', ?, ?)",
                cliente, "90076" + clientes, "Clinica de prueba " + clientes, "CP" + (char) ('A' + clientes));
        return cliente;
    }

    /** Cada llamada es su propia transacción: el orden de las llamadas es el de xmin. */
    private UUID unTelefono(UUID cliente, String telefono, boolean activo) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "telefono_cliente (k_id_telefono_cliente, n_telefono_cliente,"
                + " k_id_cliente, b_estado_activo) VALUES (?, ?, ?, ?)", id, telefono, cliente, activo);
        return id;
    }

    private List<String> telefonosPorPosicion(UUID cliente) {
        return jdbcTemplate.queryForList("SELECT n_telefono_cliente FROM " + S + "telefono_cliente"
                + " WHERE k_id_cliente = ? ORDER BY i_orden", String.class, cliente);
    }

    private List<Integer> posiciones(UUID cliente) {
        return jdbcTemplate.queryForList("SELECT i_orden FROM " + S + "telefono_cliente"
                + " WHERE k_id_cliente = ? ORDER BY i_orden", Integer.class, cliente);
    }

    @Test
    @DisplayName("los telefonos que ya estaban se numeran 1, 2, 3 en el orden en que se escribieron, por cliente")
    void rellenoPorCliente() {
        UUID uno = unCliente();
        UUID otro = unCliente();
        unTelefono(uno, "6011111111", true);
        unTelefono(otro, "6044444444", true);
        unTelefono(uno, "6012222222", true);
        unTelefono(uno, "6013333333", true);
        unTelefono(otro, "6045555555", true);

        migrarHasta("76");

        assertThat(telefonosPorPosicion(uno)).containsExactly("6011111111", "6012222222", "6013333333");
        assertThat(posiciones(uno)).containsExactly(1, 2, 3);
        assertThat(telefonosPorPosicion(otro)).containsExactly("6044444444", "6045555555");
        assertThat(posiciones(otro)).containsExactly(1, 2);
    }

    @Test
    @DisplayName("un telefono retirado tambien recibe posicion, y su numero no se reutiliza")
    void retiradosConPosicion() {
        UUID cliente = unCliente();
        unTelefono(cliente, "6011111111", false);
        unTelefono(cliente, "6012222222", true);

        migrarHasta("76");

        assertThat(posiciones(cliente)).containsExactly(1, 2);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM " + S + "telefono_cliente"
                + " WHERE i_orden IS NULL", Integer.class)).isZero();
    }

    @Test
    @DisplayName("ningun telefono ni correo que ya estaba queda escogido: nadie ha escogido todavia")
    void nadaEscogido() {
        UUID cliente = unCliente();
        unTelefono(cliente, "6011111111", true);
        jdbcTemplate.update("INSERT INTO " + S + "correo_cliente (k_id_correo_cliente, n_correo_cliente,"
                + " k_id_cliente, i_orden) VALUES (?, 'compras@ejemplo.test', ?, 1)", UUID.randomUUID(), cliente);

        migrarHasta("76");

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM " + S + "telefono_cliente"
                + " WHERE b_en_documentos", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM " + S + "correo_cliente"
                + " WHERE b_en_documentos", Integer.class)).isZero();
    }

    @Test
    @DisplayName("deja las tres CHECK y el indice unico completo de la posicion")
    void restricciones() {
        migrarHasta("76");

        assertThat(jdbcTemplate.queryForList("""
                SELECT c.conname FROM pg_constraint c
                  JOIN pg_namespace n ON n.oid = c.connamespace
                 WHERE n.nspname = ? AND c.contype = 'c' AND c.conname IN
                       ('CHK_telefono_cliente_orden', 'CHK_telefono_cliente_en_documentos',
                        'CHK_correo_cliente_en_documentos')
                 ORDER BY c.conname
                """, String.class, ESQUEMA))
                .containsExactly("CHK_correo_cliente_en_documentos", "CHK_telefono_cliente_en_documentos",
                        "CHK_telefono_cliente_orden");
        // Completo, no parcial: la posicion de un retirado tampoco se reutiliza.
        assertThat(jdbcTemplate.queryForObject("""
                SELECT indexdef FROM pg_indexes WHERE schemaname = ? AND indexname = 'UQ_telefono_cliente_orden'
                """, String.class, ESQUEMA))
                .contains("UNIQUE").contains("(k_id_cliente, i_orden)").doesNotContain("WHERE");
    }
}

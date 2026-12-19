package com.malphasos.malphasos.dataload.infrastructure.output.existing;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.dataload.application.model.ExistingRecords;
import com.malphasos.malphasos.person.application.ports.output.PersonSignaturePersistencePort;
import com.malphasos.malphasos.person.domain.person.PersonSignature;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

/**
 * Lo que ya existe, leído contra PostgreSQL con los puertos de cada módulo. Lo delicado es la cadena del
 * catálogo: un equipo apunta a su modelo, el modelo a una asociación de tipo y marca, y de ahí salen los
 * tres nombres con que se reconoce.
 *
 * <p>Inserta con SQL y comprueba con {@code contains}: la base es compartida, y otras clases dejan sus filas.
 * Las suyas no las deja: cada fila que inserta se anota y se borra al terminar, de la última a la primera,
 * que es el orden de las foráneas. Sin eso, la sede y las órdenes de la cadena impedían a las clases que
 * vacían {@code sede} y {@code cliente} limpiar sus propias filas cuando Surefire las corría después.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Sql(
        statements = {
            "DELETE FROM lectura_certificado WHERE k_id_equipo_patron IN (SELECT k_id_equipo_patron FROM equipo_patron WHERE k_serie LIKE 'CARGA-%')",
            "DELETE FROM certificado_anterior_patron WHERE k_id_equipo_patron IN (SELECT k_id_equipo_patron FROM equipo_patron WHERE k_serie LIKE 'CARGA-%')",
            "DELETE FROM equipo_patron WHERE k_serie LIKE 'CARGA-%'",
            "DELETE FROM firma_persona WHERE k_identificador IN (SELECT k_identificador FROM persona WHERE n_primer_nombre = 'Carga')",
            "DELETE FROM persona WHERE n_primer_nombre = 'Carga'"
        },
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ExistingRecordsAdapterTest {

    @Autowired private ExistingRecordsAdapter adaptador;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PersonSignaturePersistencePort firmas;

    /** Lo insertado por la prueba en curso, la última fila arriba. */
    private final Deque<Insertada> insertadas = new ArrayDeque<>();

    private record Insertada(String tabla, String llave, UUID id) {}

    private UUID inserta(String tabla, String llave, UUID id, String sql, Object... argumentos) {
        jdbcTemplate.update(sql, argumentos);
        insertadas.push(new Insertada(tabla, llave, id));
        return id;
    }

    @AfterEach
    void borraLoInsertado() {
        while (!insertadas.isEmpty()) {
            Insertada fila = insertadas.pop();
            jdbcTemplate.update("DELETE FROM " + fila.tabla() + " WHERE " + fila.llave() + " = ?", fila.id());
        }
    }

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 7};

    private static String unico() {
        return String.format("%010d", Math.floorMod(System.nanoTime(), 10_000_000_000L));
    }

    @Test
    @DisplayName("un equipo se lee con su serie y el tipo, la marca y el nombre de su modelo")
    void laCadenaDelCatalogo() {
        String u = unico();
        UUID tipo = UUID.randomUUID();
        inserta("tipo_equipo", "k_id_tipo_equipo", tipo, """
                INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,
                                         t_recomendaciones_cuidado, t_tecnologia_predominante)
                VALUES (?, ?, 'Definicion', 'Cuidados', 'Electronica')""", tipo, "Tipo " + u);
        UUID marca = UUID.randomUUID();
        inserta("marca", "k_id_marca", marca, "INSERT INTO marca (k_id_marca, n_nombre_marca) VALUES (?, ?)", marca, "Marca " + u);
        UUID asociacion = UUID.randomUUID();
        inserta("equipo", "k_id_equipo", asociacion,
                "INSERT INTO equipo (k_id_equipo, k_id_tipo_equipo, k_id_marca) VALUES (?, ?, ?)", asociacion, tipo, marca);
        UUID fabricante = UUID.randomUUID();
        inserta("fabricante", "k_id_fabricante", fabricante,
                "INSERT INTO fabricante (k_id_fabricante, n_nombre_fabricante) VALUES (?, ?)", fabricante, "Fabricante " + u);
        UUID modelo = UUID.randomUUID();
        inserta("modelo", "k_id_modelo", modelo,
                "INSERT INTO modelo (k_id_modelo, n_nombre_modelo, k_id_fabricante, k_id_equipo) VALUES (?, ?, ?, ?)",
                modelo, "Carga " + u, fabricante, asociacion);

        UUID cliente = UUID.randomUUID();
        inserta("cliente", "k_id_cliente", cliente,
                "INSERT INTO cliente (k_id_cliente, k_documento, n_tipo_identificacion, n_razon_social) VALUES (?, ?, 'NIT_juridico', ?)",
                cliente, u, "Cliente " + u);
        UUID pais = UUID.randomUUID();
        inserta("pais", "k_id_pais", pais, "INSERT INTO pais (k_id_pais, k_codigo_iso, n_nombre_pais) VALUES (?, ?, ?)",
                pais, CodigoIsoLibre.en(jdbcTemplate), "Pais " + u);
        UUID ciudad = UUID.randomUUID();
        inserta("ciudad", "k_id_ciudad", ciudad, "INSERT INTO ciudad (k_id_ciudad, n_nombre_ciudad, k_id_pais) VALUES (?, ?, ?)",
                ciudad, "Ciudad " + u, pais);
        UUID sede = UUID.randomUUID();
        inserta("sede", "k_id_sede", sede, """
                INSERT INTO sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero, k_id_cliente, k_id_ciudad)
                VALUES (?, ?, '1', '2', '3', ?, ?)""", sede, "Sede " + u, cliente, ciudad);
        UUID area = UUID.randomUUID();
        inserta("area_servicio", "k_id_area_servicio", area,
                "INSERT INTO area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede) VALUES (?, ?, ?)", area, "Area " + u, sede);
        UUID equipo = UUID.randomUUID();
        inserta("equipo_cliente", "k_id_equipo_cliente", equipo,
                "INSERT INTO equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo, k_id_area_servicio) VALUES (?, ?, ?, ?)",
                equipo, "CARGA-" + u, modelo, area);

        UUID activa = UUID.randomUUID();
        inserta("orden_trabajo", "k_id_orden_trabajo", activa, """
                INSERT INTO orden_trabajo (k_id_orden_trabajo, k_id_sede, f_fecha_mantenimiento, n_periodicidad, t_tipo_servicio)
                VALUES (?, ?, ?, 'MENSUAL', 'PREVENTIVO')""", activa, sede, LocalDate.of(2025, 3, 10));
        UUID cancelada = UUID.randomUUID();
        inserta("orden_trabajo", "k_id_orden_trabajo", cancelada, """
                INSERT INTO orden_trabajo (k_id_orden_trabajo, k_id_sede, f_fecha_mantenimiento, n_periodicidad,
                                           t_tipo_servicio, b_estado_activo)
                VALUES (?, ?, ?, 'MENSUAL', 'PREVENTIVO', false)""", cancelada, sede, LocalDate.of(2025, 4, 1));

        ExistingRecords existentes = adaptador.read();

        ExistingRecords.ModelName nombre = new ExistingRecords.ModelName("Tipo " + u, "Marca " + u, "Carga " + u);
        assertThat(existentes.modelos()).contains(nombre);
        assertThat(existentes.equipos()).describedAs("con el documento de su cliente, que dice si es el mismo equipo")
                .contains(new ExistingRecords.EquipmentName(nombre, "CARGA-" + u, u));
        assertThat(existentes.marcas()).contains("Marca " + u);
        assertThat(existentes.tiposEquipo()).contains("Tipo " + u);
        assertThat(existentes.fabricantes()).contains("Fabricante " + u);
        assertThat(existentes.clientes()).describedAs("con el día de su orden activa, y no el de la cancelada")
                .contains(new ExistingRecords.ExistingClient(u,
                        List.of(new ExistingRecords.ExistingSite("Sede " + u, List.of("Area " + u))),
                        List.of(LocalDate.of(2025, 3, 10))));
    }

    private String unaPersona(String tipo, boolean conFirma) {
        UUID id = UUID.randomUUID();
        String cedula = unico();
        jdbcTemplate.update("""
                INSERT INTO persona (k_identificador, k_cedula, n_primer_nombre, n_primer_apellido, t_tipo_persona)
                VALUES (?, ?, 'Carga', 'Prueba', ?)""", id, cedula, tipo);
        if (conFirma) {
            firmas.save(id, new PersonSignature(PNG, LocalDateTime.of(2026, 11, 7, 9, 0)));
        }
        return cedula;
    }

    @Test
    @DisplayName("con firma cuenta la gente de la casa que la guardo: un supervisor no firma, y su firma no cuenta")
    void lasFirmas() {
        String conFirma = unaPersona("ENGINEER", true);
        String sinFirma = unaPersona("ENGINEER", false);
        String administrador = unaPersona("ADMIN", true);
        String supervisor = unaPersona("SUPERVISOR", true);

        ExistingRecords existentes = adaptador.read();

        assertThat(existentes.cedulas()).contains(conFirma, sinFirma, administrador, supervisor);
        assertThat(existentes.cedulasConFirma()).contains(conFirma, administrador).doesNotContain(sinFirma, supervisor);
    }

    @Test
    @DisplayName("lo retirado no se reconoce: una marca dada de baja no cuenta como existente")
    void loRetiradoNo() {
        String u = unico();
        UUID retirada = UUID.randomUUID();
        inserta("marca", "k_id_marca", retirada,
                "INSERT INTO marca (k_id_marca, n_nombre_marca, b_estado_activo) VALUES (?, ?, false)", retirada, "Retirada " + u);

        assertThat(adaptador.read().marcas()).doesNotContain("Retirada " + u);
    }
}

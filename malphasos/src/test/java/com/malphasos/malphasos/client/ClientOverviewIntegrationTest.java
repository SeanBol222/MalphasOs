package com.malphasos.malphasos.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.client.application.model.AreaEquipment;
import com.malphasos.malphasos.client.application.model.ClientOverview;
import com.malphasos.malphasos.client.application.model.ClientOverviewQuery;
import com.malphasos.malphasos.client.application.ports.input.ClientOverviewServicePort;
import com.malphasos.malphasos.client.application.ports.output.ClientEquipmentStatsPort;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;

/**
 * El listado de clientes (2026-12-04), contra PostgreSQL real: la página, la búsqueda, el alcance y lo que se
 * cuenta de cada cliente. Los equipos los da {@code equipment} por área, y aquí van de un doble: lo que se
 * prueba es cómo se suman por cliente.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Sql(
        statements = {"DELETE FROM area_servicio", "DELETE FROM sede", "DELETE FROM cliente"},
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ClientOverviewIntegrationTest {

    @Autowired private ClientOverviewServicePort servicio;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean private ClientEquipmentStatsPort equipos;

    private UUID pais;

    private String unico() {
        return String.format("%010d", Math.floorMod(System.nanoTime(), 10_000_000_000L));
    }

    private UUID unaCiudad(String nombre) {
        if (pais == null) {
            pais = UUID.randomUUID();
            jdbcTemplate.update(
                    "INSERT INTO pais (k_id_pais, k_codigo_iso, n_nombre_pais) VALUES (?, ?, ?)",
                    pais, CodigoIsoLibre.en(jdbcTemplate), "Pais " + unico());
        }
        UUID ciudad = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO ciudad (k_id_ciudad, n_nombre_ciudad, k_id_pais) VALUES (?, ?, ?)",
                ciudad, nombre, pais);
        return ciudad;
    }

    private UUID unCliente(String razonSocial, String sigla, boolean activo) {
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO cliente (k_id_cliente, k_documento, n_tipo_identificacion, n_razon_social, b_estado_activo) VALUES (?, ?, 'NIT_juridico', ?, ?)",
                cliente, unico(), razonSocial, activo);
        jdbcTemplate.update("UPDATE cliente SET n_sigla = ? WHERE k_id_cliente = ?", sigla, cliente);
        return cliente;
    }

    private UUID unaSede(UUID cliente, UUID ciudad, boolean abierta) {
        UUID sede = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero, k_id_cliente, k_id_ciudad, b_estado_activo)
                VALUES (?, ?, '10', '20', '30', ?, ?, ?)
                """,
                sede, "Sede " + unico(), cliente, ciudad, abierta);
        return sede;
    }

    private UUID unArea(UUID sede) {
        UUID area = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede) VALUES (?, ?, ?)",
                area, "Area " + unico(), sede);
        return area;
    }

    private static ClientOverviewQuery consulta(String texto) {
        return new ClientOverviewQuery(texto, false, false, 0, 15);
    }

    @Test
    @DisplayName("cada cliente con sus sedes abiertas y las ciudades de esas sedes, por nombre y sin repetir")
    void sedesYCiudades() {
        UUID bogota = unaCiudad("Bogotá");
        UUID chia = unaCiudad("Chía");
        UUID cali = unaCiudad("Cali");
        UUID hospital = unCliente("Hospital Central", "HCEN", true);
        unaSede(hospital, chia, true);
        unaSede(hospital, bogota, true);
        unaSede(hospital, bogota, true);
        // Cerrada: ni cuenta ni pone su ciudad.
        unaSede(hospital, cali, false);

        ClientOverview.Row fila = servicio.list(consulta(null), ReadScope.unrestricted()).filas().getFirst();

        assertThat(fila.sedes()).isEqualTo(3);
        assertThat(fila.ciudades()).containsExactly("Bogotá", "Chía");
        assertThat(fila.sigla()).isEqualTo("HCEN");
    }

    @Test
    @DisplayName("por razon social sin distinguir mayusculas ni tildes, y por paginas con el total de la busqueda")
    void ordenYPaginas() {
        unCliente("zeta laboratorio", "ZETA", true);
        unCliente("Árbol de la Vida", "ARBV", true);
        unCliente("Clínica Modelia", "CLIM", true);
        unCliente("banco de sangre", "BANS", true);

        ClientOverview primera = servicio.list(new ClientOverviewQuery(null, false, false, 0, 3),
                ReadScope.unrestricted());
        ClientOverview segunda = servicio.list(new ClientOverviewQuery(null, false, false, 1, 3),
                ReadScope.unrestricted());

        assertThat(primera.filas()).extracting(ClientOverview.Row::razonSocial)
                .containsExactly("Árbol de la Vida", "banco de sangre", "Clínica Modelia");
        assertThat(segunda.filas()).extracting(ClientOverview.Row::razonSocial).containsExactly("zeta laboratorio");
        assertThat(primera.total()).isEqualTo(4);
        assertThat(segunda.total()).isEqualTo(4);
    }

    @Test
    @DisplayName("busca en la razon social, la sigla y el documento, sin tildes ni mayusculas; el total sigue a la busqueda")
    void busca() {
        unCliente("Clínica del Norte", "CDNO", true);
        UUID policia = unCliente("Hospital de la Policía", "HPOL", true);
        jdbcTemplate.update("UPDATE cliente SET k_documento = '830067597' WHERE k_id_cliente = ?", policia);

        assertThat(servicio.list(consulta("CLINICA"), ReadScope.unrestricted()).filas())
                .extracting(ClientOverview.Row::sigla).containsExactly("CDNO");
        assertThat(servicio.list(consulta("hpol"), ReadScope.unrestricted()).filas())
                .extracting(ClientOverview.Row::sigla).containsExactly("HPOL");
        assertThat(servicio.list(consulta("0675"), ReadScope.unrestricted()).filas())
                .extracting(ClientOverview.Row::sigla).containsExactly("HPOL");
        // Es texto y no patrón: «_» no casa con cualquier letra.
        assertThat(servicio.list(consulta("cl_nica"), ReadScope.unrestricted()).total()).isZero();
        assertThat(servicio.list(consulta("policia"), ReadScope.unrestricted()).total()).isEqualTo(1);
    }

    @Test
    @DisplayName("activos por defecto, retirados al pedirlos; los totales son siempre de los activos")
    void retiradosYTotales() {
        UUID bogota = unaCiudad("Bogotá");
        UUID activo = unCliente("Hospital Central", "HCEN", true);
        unaSede(activo, bogota, true);
        unaSede(activo, bogota, true);
        UUID retirado = unCliente("Clínica Vieja", "CVIE", false);
        unaSede(retirado, bogota, true);

        ClientOverview activos = servicio.list(consulta(null), ReadScope.unrestricted());
        ClientOverview retirados = servicio.list(new ClientOverviewQuery(null, true, false, 0, 15),
                ReadScope.unrestricted());

        assertThat(activos.filas()).extracting(ClientOverview.Row::id).containsExactly(activo);
        assertThat(retirados.filas()).extracting(ClientOverview.Row::id).containsExactly(retirado);
        assertThat(retirados.totales()).isEqualTo(new ClientOverview.Totals(1, 2, null));
        assertThat(activos.totales()).isEqualTo(retirados.totales());
    }

    @Test
    @DisplayName("una cuenta de cliente ve solo los suyos, en la pagina y en los totales; sin ninguno, nada")
    void alcance() {
        UUID bogota = unaCiudad("Bogotá");
        UUID suyo = unCliente("Hospital Central", "HCEN", true);
        unaSede(suyo, bogota, true);
        UUID ajeno = unCliente("Clínica Ajena", "CAJE", true);
        unaSede(ajeno, bogota, true);
        unaSede(ajeno, bogota, true);

        ClientOverview visto = servicio.list(consulta(null), ReadScope.ofClients(Set.of(suyo)));

        assertThat(visto.filas()).extracting(ClientOverview.Row::id).containsExactly(suyo);
        assertThat(visto.total()).isEqualTo(1);
        assertThat(visto.totales()).isEqualTo(new ClientOverview.Totals(1, 1, null));
        assertThat(servicio.list(consulta(null), ReadScope.ofClients(Set.of())).filas()).isEmpty();
    }

    @Test
    @DisplayName("los equipos de todas sus areas, abiertas o no, se suman por cliente con el ultimo servicio mas reciente")
    void equiposPorCliente() {
        UUID bogota = unaCiudad("Bogotá");
        UUID hospital = unCliente("Hospital Central", "HCEN", true);
        UUID sedeAbierta = unaSede(hospital, bogota, true);
        UUID urgencias = unArea(sedeAbierta);
        UUID laboratorio = unArea(sedeAbierta);
        UUID bodega = unArea(unaSede(hospital, bogota, false));
        UUID clinica = unCliente("Clínica Modelia", "CLIM", true);
        UUID consulta = unArea(unaSede(clinica, bogota, true));
        UUID retirado = unCliente("Zeta Retirada", "ZRET", false);
        UUID deRetirado = unArea(unaSede(retirado, bogota, true));
        LocalDateTime antes = LocalDateTime.of(2024, 11, 13, 12, 0);
        LocalDateTime despues = LocalDateTime.of(2024, 12, 16, 12, 0);
        when(equipos.equipmentByArea(any())).thenAnswer(llamada -> {
            Collection<UUID> pedidas = llamada.getArgument(0);
            return List.of(
                            new AreaEquipment(urgencias, 2, antes),
                            new AreaEquipment(laboratorio, 3, despues),
                            new AreaEquipment(bodega, 1, null),
                            new AreaEquipment(consulta, 4, null),
                            new AreaEquipment(deRetirado, 7, antes))
                    .stream().filter(area -> pedidas.contains(area.idArea())).toList();
        });

        ClientOverview listado = servicio.list(new ClientOverviewQuery(null, false, true, 0, 15),
                ReadScope.unrestricted());

        ClientOverview.Row primero = listado.filas().get(0);
        assertThat(primero.razonSocial()).isEqualTo("Clínica Modelia");
        assertThat(primero.equipos()).isEqualTo(4);
        assertThat(primero.ultimoServicio()).isNull();
        ClientOverview.Row segundo = listado.filas().get(1);
        assertThat(segundo.equipos()).isEqualTo(6);
        assertThat(segundo.ultimoServicio()).isEqualTo(despues);
        // El total es de los activos: los siete del retirado no cuentan.
        assertThat(listado.totales().equipos()).isEqualTo(10);
    }

    @Test
    @DisplayName("sin poder leer equipos no se preguntan, y van nulos en las filas y en los totales")
    void sinEquipos() {
        unaSede(unCliente("Hospital Central", "HCEN", true), unaCiudad("Bogotá"), true);

        ClientOverview listado = servicio.list(consulta(null), ReadScope.unrestricted());

        assertThat(listado.filas().getFirst().equipos()).isNull();
        assertThat(listado.totales().equipos()).isNull();
        verify(equipos, never()).equipmentByArea(any());
    }
}

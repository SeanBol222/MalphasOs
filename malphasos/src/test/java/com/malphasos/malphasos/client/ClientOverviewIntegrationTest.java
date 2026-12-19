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
import com.malphasos.malphasos.client.application.model.ClientSituation;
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
        statements = {
            "DELETE FROM area_servicio", "DELETE FROM sede", "DELETE FROM supervisor_cliente",
            "DELETE FROM persona WHERE n_primer_nombre = 'SupervisorDePrueba'", "DELETE FROM cliente"},
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ClientOverviewIntegrationTest {

    @Autowired private ClientOverviewServicePort servicio;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean private ClientEquipmentStatsPort equipos;

    private UUID pais;

    private String unico() {
        return String.format("%010d", Math.floorMod(System.nanoTime(), 10_000_000_000L));
    }

    /**
     * Un {@link #unico()} que no contiene {@code texto}, para que una búsqueda de ese texto no lo encuentre por
     * azar.
     */
    private String unicoSin(String texto) {
        String valor;
        do {
            valor = unico();
        } while (valor.contains(texto));
        return valor;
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
        UUID norte = unCliente("Clínica del Norte", "CDNO", true);
        // Su documento sale de unico(): si por azar contuviera «0675», la búsqueda de abajo también lo encontraría.
        jdbcTemplate.update("UPDATE cliente SET k_documento = ? WHERE k_id_cliente = ?", unicoSin("0675"), norte);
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
    @DisplayName("con equipos, el total de una cuenta de cliente cuenta solo los equipos de los suyos")
    void alcanceEnLosEquipos() {
        UUID bogota = unaCiudad("Bogotá");
        UUID suyo = unCliente("Hospital Central", "HCEN", true);
        UUID suArea = unArea(unaSede(suyo, bogota, true));
        UUID ajeno = unCliente("Clínica Ajena", "CAJE", true);
        UUID areaAjena = unArea(unaSede(ajeno, bogota, true));
        when(equipos.equipmentByArea(any())).thenAnswer(llamada -> {
            Collection<UUID> pedidas = llamada.getArgument(0);
            return List.of(new AreaEquipment(suArea, 3, 0, null), new AreaEquipment(areaAjena, 5, 0, null))
                    .stream().filter(area -> pedidas.contains(area.idArea())).toList();
        });

        ClientOverview visto = servicio.list(new ClientOverviewQuery(null, false, true, 0, 15),
                ReadScope.ofClients(Set.of(suyo)));

        assertThat(visto.filas()).extracting(ClientOverview.Row::id).containsExactly(suyo);
        assertThat(visto.totales().equipos()).isEqualTo(3);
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
                            new AreaEquipment(urgencias, 2, 0, antes),
                            new AreaEquipment(laboratorio, 3, 1, despues),
                            new AreaEquipment(bodega, 1, 0, null),
                            new AreaEquipment(consulta, 4, 0, null),
                            new AreaEquipment(deRetirado, 7, 0, antes))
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
        assertThat(segundo.fueraDeServicio()).isEqualTo(1);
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
        assertThat(listado.filas().getFirst().fueraDeServicio()).isNull();
        assertThat(listado.totales().equipos()).isNull();
        assertThat(listado.situaciones()).isNull();
        verify(equipos, never()).equipmentByArea(any());
    }

    private UUID unSupervisor(UUID... clientes) {
        UUID persona = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO persona (k_identificador, k_cedula, n_primer_nombre, n_primer_apellido, t_tipo_persona)
                VALUES (?, ?, 'SupervisorDePrueba', 'Prueba', 'SUPERVISOR')
                """,
                persona, unico());
        for (UUID cliente : clientes) {
            jdbcTemplate.update(
                    "INSERT INTO supervisor_cliente (k_identificador, k_id_cliente, b_estado_activo) VALUES (?, ?, true)",
                    persona, cliente);
        }
        return persona;
    }

    private static ClientOverviewQuery conFiltros(UUID ciudad, UUID supervisor, ClientSituation situacion) {
        return new ClientOverviewQuery(null, false, true, ciudad, supervisor, situacion, 0, 15);
    }

    @Test
    @DisplayName("por ciudad: los que tienen una sede abierta en ella; la de una sede cerrada no cuenta (2026-12-06)")
    void porCiudad() {
        UUID bogota = unaCiudad("Bogotá");
        UUID cali = unaCiudad("Cali");
        UUID enBogota = unCliente("Hospital Central", "HCEN", true);
        unaSede(enBogota, bogota, true);
        UUID cerradaEnBogota = unCliente("Clínica Modelia", "CLIM", true);
        unaSede(cerradaEnBogota, bogota, false);
        unaSede(cerradaEnBogota, cali, true);

        ClientOverview listado = servicio.list(conFiltros(bogota, null, null), ReadScope.unrestricted());

        assertThat(listado.filas()).extracting(ClientOverview.Row::id).containsExactly(enBogota);
        assertThat(listado.total()).isEqualTo(1);
    }

    @Test
    @DisplayName("por supervisor: los que supervisa esa persona y no los demas (2026-12-06)")
    void porSupervisor() {
        UUID uno = unCliente("Hospital Central", "HCEN", true);
        UUID otro = unCliente("Clínica Modelia", "CLIM", true);
        UUID zeta = unCliente("Zeta Laboratorio", "ZETA", true);
        UUID supervisor = unSupervisor(uno, otro);
        // La Zeta la supervisó y ya no: relevada, no cuenta.
        jdbcTemplate.update(
                "INSERT INTO supervisor_cliente (k_identificador, k_id_cliente, b_estado_activo) VALUES (?, ?, false)",
                supervisor, zeta);

        ClientOverview listado = servicio.list(conFiltros(null, supervisor, null), ReadScope.unrestricted());

        assertThat(listado.filas()).extracting(ClientOverview.Row::id).containsExactly(otro, uno);
    }

    @Test
    @DisplayName("los recuadros cuentan cada situacion sobre lo filtrado, y elegir una acota la pagina y su total (2026-12-06)")
    void situaciones() {
        UUID bogota = unaCiudad("Bogotá");
        UUID cali = unaCiudad("Cali");
        // Con uno fuera de servicio y servicio reciente.
        UUID conFuera = unCliente("Hospital Central", "HCEN", true);
        UUID areaConFuera = unArea(unaSede(conFuera, bogota, true));
        // Con equipos y el último servicio de hace año y medio: más de un año, menos de dos.
        UUID olvidado = unCliente("Clínica Modelia", "CLIM", true);
        UUID areaOlvidada = unArea(unaSede(olvidado, bogota, true));
        // Con equipos que nunca tuvieron servicio: también lleva un año sin él.
        UUID nunca = unCliente("Laboratorio Andino", "LAND", true);
        UUID areaNunca = unArea(unaSede(nunca, bogota, true));
        // Sin equipos.
        UUID vacio = unCliente("Óptica Vacía", "OVAC", true);
        unArea(unaSede(vacio, bogota, true));
        // En otra ciudad: no cuenta cuando se filtra por Bogotá.
        UUID enCali = unCliente("Zeta Cali", "ZCAL", true);
        UUID areaCali = unArea(unaSede(enCali, cali, true));

        LocalDateTime reciente = LocalDateTime.now().minusMonths(2);
        when(equipos.equipmentByArea(any())).thenAnswer(llamada -> {
            Collection<UUID> pedidas = llamada.getArgument(0);
            return List.of(
                            new AreaEquipment(areaConFuera, 5, 2, reciente),
                            new AreaEquipment(areaOlvidada, 3, 0, LocalDateTime.now().minusMonths(18)),
                            new AreaEquipment(areaNunca, 1, 0, null),
                            new AreaEquipment(areaCali, 4, 4, reciente))
                    .stream().filter(area -> pedidas.contains(area.idArea())).toList();
        });

        ClientOverview todos = servicio.list(conFiltros(bogota, null, null), ReadScope.unrestricted());
        assertThat(todos.situaciones()).isEqualTo(new ClientOverview.Situations(4, 1, 2, 1));
        assertThat(todos.total()).isEqualTo(4);

        ClientOverview fuera = servicio.list(
                conFiltros(bogota, null, ClientSituation.FUERA_DE_SERVICIO), ReadScope.unrestricted());
        assertThat(fuera.filas()).extracting(ClientOverview.Row::id).containsExactly(conFuera);
        assertThat(fuera.total()).isEqualTo(1);
        assertThat(fuera.filas().getFirst().fueraDeServicio()).isEqualTo(2);
        // Los recuadros no cambian al elegir uno: dicen cuántos hay de cada uno.
        assertThat(fuera.situaciones()).isEqualTo(todos.situaciones());

        assertThat(servicio.list(conFiltros(bogota, null, ClientSituation.SIN_SERVICIO_UN_ANIO),
                        ReadScope.unrestricted()).filas())
                .extracting(ClientOverview.Row::id).containsExactly(olvidado, nunca);
        assertThat(servicio.list(conFiltros(bogota, null, ClientSituation.SIN_EQUIPOS),
                        ReadScope.unrestricted()).filas())
                .extracting(ClientOverview.Row::id).containsExactly(vacio);
    }

    @Test
    @DisplayName("una situacion que nadie cumple da una pagina vacia con los recuadros contados (2026-12-06)")
    void situacionVacia() {
        unArea(unaSede(unCliente("Hospital Central", "HCEN", true), unaCiudad("Bogotá"), true));

        ClientOverview listado = servicio.list(
                conFiltros(null, null, ClientSituation.FUERA_DE_SERVICIO), ReadScope.unrestricted());

        assertThat(listado.filas()).isEmpty();
        assertThat(listado.total()).isZero();
        assertThat(listado.situaciones()).isEqualTo(new ClientOverview.Situations(1, 0, 0, 1));
    }

    @Test
    @DisplayName("sin poder leer equipos la situacion no se aplica (2026-12-06)")
    void situacionSinEquipos() {
        unCliente("Hospital Central", "HCEN", true);

        ClientOverview listado = servicio.list(
                new ClientOverviewQuery(null, false, false, null, null, ClientSituation.SIN_EQUIPOS, 0, 15),
                ReadScope.unrestricted());

        assertThat(listado.total()).isEqualTo(1);
    }
}

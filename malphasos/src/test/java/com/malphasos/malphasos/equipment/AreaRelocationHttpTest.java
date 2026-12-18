package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.client.application.ports.input.ServiceAreaServicePort;
import com.malphasos.malphasos.client.application.services.serviceArea.commands.CreateServiceAreaCommand;
import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.DecommissionClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RegisterClientEquipmentCommand;
import com.malphasos.malphasos.equipment.domain.brand.Brand;
import com.malphasos.malphasos.equipment.domain.clientEquipment.events.ClientEquipmentRelocatedEvent;
import com.malphasos.malphasos.equipment.domain.equipment.Equipment;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.manufacturer.Manufacturer;
import com.malphasos.malphasos.equipment.domain.model.Model;
import com.malphasos.malphasos.equipment.infrastructure.output.BrandPersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.EquipmentPersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.EquipmentTypePersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.ManufacturerPersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.ModelPersistenceAdapter;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Cerrar un área y pasar sus equipos (2026-12-18, R15, R16, R20 y R21), de punta a punta por el API, con los
 * servicios de verdad y un PostgreSQL real: lo que las pruebas del constructor cubrían solo con dobles o solo
 * desde el servicio.
 *
 * <ul>
 *   <li>el rechazo {@code ERR_EQUIPMENT_021} con una orden de trabajo de verdad sin ejecutar, y que una orden
 *       retirada ya no retiene a su equipo;
 *   <li>el tope de 500 por petición, en su borde exacto;
 *   <li>un lote rechazado entero responde 200 sin tocar nada ni publicar nada;
 *   <li>el mismo lote enviado dos veces: la segunda no publica ningún evento;
 *   <li>el área de destino cerrada o inexistente;
 *   <li>el {@code DELETE} del área: 409 con equipos, 204 tras pasarlos y 204 otra vez, ya cerrada.
 * </ul>
 *
 * <p>Sin {@code @Transactional} en la clase: cada petición confirma su transacción como en la aplicación, y por
 * eso cada prueba borra, por identificador y en orden inverso, lo que insertó.
 */
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
@Import(TestcontainersConfiguration.class)
class AreaRelocationHttpTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ApplicationEvents eventos;
    @Autowired private ServiceAreaServicePort serviceAreaServicePort;
    @Autowired private ClientEquipmentServicePort clientEquipmentServicePort;
    @Autowired private ManufacturerPersistenceAdapter manufacturerAdapter;
    @Autowired private BrandPersistenceAdapter brandAdapter;
    @Autowired private EquipmentTypePersistenceAdapter equipmentTypeAdapter;
    @Autowired private EquipmentPersistenceAdapter equipmentAdapter;
    @Autowired private ModelPersistenceAdapter modelAdapter;
    @Autowired private JdbcTemplate jdbcTemplate;

    private final List<UUID> reportes = new ArrayList<>();
    private final List<UUID> ordenes = new ArrayList<>();
    private final List<UUID> equipos = new ArrayList<>();
    private final List<UUID> modelos = new ArrayList<>();
    private final List<UUID> asociaciones = new ArrayList<>();
    private final List<UUID> tipos = new ArrayList<>();
    private final List<UUID> marcas = new ArrayList<>();
    private final List<UUID> fabricantes = new ArrayList<>();
    private final List<UUID> areas = new ArrayList<>();
    private final List<UUID> sedes = new ArrayList<>();
    private final List<UUID> ciudades = new ArrayList<>();
    private final List<UUID> paises = new ArrayList<>();
    private final List<UUID> clientes = new ArrayList<>();

    @AfterEach
    void borrarLoInsertado() {
        borrar("reporte_servicio", "k_id_reporte_servicio", reportes);
        borrar("orden_trabajo", "k_id_orden_trabajo", ordenes);
        borrar("equipo_cliente", "k_id_equipo_cliente", equipos);
        borrar("modelo", "k_id_modelo", modelos);
        borrar("equipo", "k_id_equipo", asociaciones);
        borrar("tipo_equipo", "k_id_tipo_equipo", tipos);
        borrar("marca", "k_id_marca", marcas);
        borrar("fabricante", "k_id_fabricante", fabricantes);
        borrar("area_servicio", "k_id_area_servicio", areas);
        borrar("sede", "k_id_sede", sedes);
        borrar("ciudad", "k_id_ciudad", ciudades);
        borrar("pais", "k_id_pais", paises);
        borrar("cliente", "k_id_cliente", clientes);
    }

    private void borrar(String tabla, String columna, List<UUID> ids) {
        for (UUID id : ids) {
            jdbcTemplate.update("DELETE FROM " + tabla + " WHERE " + columna + " = ?", id);
        }
        ids.clear();
    }

    private static String unico() {
        return String.valueOf(System.nanoTime());
    }

    private UUID unCliente() {
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO cliente (k_id_cliente, k_documento, n_tipo_identificacion, n_razon_social)
                VALUES (?, ?, 'NIT_juridico', 'Clinica de Prueba QA')
                """,
                cliente, String.valueOf(System.nanoTime() % 10_000_000_000L));
        clientes.add(cliente);

        return cliente;
    }

    private UUID unaSedeDe(UUID cliente) {
        UUID pais = UUID.randomUUID();
        UUID ciudad = UUID.randomUUID();
        UUID sede = UUID.randomUUID();
        long n = System.nanoTime();

        jdbcTemplate.update("INSERT INTO pais (k_id_pais, k_codigo_iso, n_nombre_pais) VALUES (?, ?, ?)",
                pais, CodigoIsoLibre.en(jdbcTemplate), "Pais " + n);
        paises.add(pais);
        jdbcTemplate.update("INSERT INTO ciudad (k_id_ciudad, n_nombre_ciudad, k_id_pais) VALUES (?, ?, ?)",
                ciudad, "Ciudad " + n, pais);
        ciudades.add(ciudad);
        jdbcTemplate.update(
                """
                INSERT INTO sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero, k_id_cliente, k_id_ciudad)
                VALUES (?, ?, '10', '20', '30-40', ?, ?)
                """,
                sede, "Sede " + n, cliente, ciudad);
        sedes.add(sede);

        return sede;
    }

    private UUID unArea(UUID sede, String nombre) {
        UUID area = serviceAreaServicePort.create(new CreateServiceAreaCommand(nombre, sede)).getId();
        areas.add(area);

        return area;
    }

    private UUID unModelo() {
        Manufacturer fabricante = manufacturerAdapter.save(Manufacturer.create("Fabricante " + unico(), null));
        fabricantes.add(fabricante.getId());
        Brand marca = brandAdapter.save(Brand.create("Marca " + unico()));
        marcas.add(marca.getId());
        EquipmentType tipo = equipmentTypeAdapter.save(EquipmentType.create(
                "Tipo " + unico(), "Definicion", "Cuidados", "Electronica", null, null, List.of()));
        tipos.add(tipo.getId());
        Equipment asociacion = equipmentAdapter.save(Equipment.create(tipo.getId(), marca.getId()));
        asociaciones.add(asociacion.getId());
        Model modelo = modelAdapter.save(Model.create("Modelo " + unico(), null, fabricante.getId(), asociacion.getId()));
        modelos.add(modelo.getId());

        return modelo.getId();
    }

    private UUID unEquipoEn(UUID area, UUID modelo) {
        UUID equipo = clientEquipmentServicePort.register(new RegisterClientEquipmentCommand(
                "SN-" + unico(), modelo, area, null, null, null)).getId();
        equipos.add(equipo);

        return equipo;
    }

    /** Una orden de la sede en el estado dado, con un borrador de reporte para el equipo: así la ve el traslado. */
    private UUID unaOrdenCon(UUID sede, UUID equipo) {
        UUID orden = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO orden_trabajo (k_id_orden_trabajo, k_id_sede, f_fecha_mantenimiento,
                                           n_periodicidad, t_tipo_servicio)
                VALUES (?, ?, ?, 'MENSUAL', 'PREVENTIVO')
                """,
                orden, sede, LocalDate.now());
        ordenes.add(orden);
        UUID reporte = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo, k_id_equipo_cliente,
                                              t_estado_reporte)
                VALUES (?, ?, ?, 'BORRADOR')
                """,
                reporte, orden, equipo);
        reportes.add(reporte);

        return orden;
    }

    private UUID areaEnLaFila(UUID equipo) {
        return jdbcTemplate.queryForObject(
                "SELECT k_id_area_servicio FROM equipo_cliente WHERE k_id_equipo_cliente = ?", UUID.class, equipo);
    }

    private boolean abierta(UUID area) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT b_estado_activo FROM area_servicio WHERE k_id_area_servicio = ?", Boolean.class, area));
    }

    private ResultActions pasar(UUID destino, List<UUID> ids) throws Exception {
        String cuerpo = ids.stream().map(id -> "\"" + id + "\"").collect(Collectors.joining(",", "[", "]"));

        return mockMvc.perform(patch("/v1/api/client-equipments/service-area/" + destino)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"idsEquipos\": " + cuerpo + "}"));
    }

    private List<UUID> trasladosPublicados() {
        return eventos.stream(ClientEquipmentRelocatedEvent.class)
                .map(e -> UUID.fromString(e.metadata().aggregateId()))
                .toList();
    }

    // ------------------------------------------------------------------------
    // R21: una orden de verdad sin ejecutar retiene a su equipo
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("un equipo con un borrador en una orden sin ejecutar vuelve con 021 y se queda; los demas pasan")
    void ordenSinEjecutarDePuntaAPunta() throws Exception {
        UUID sede = unaSedeDe(unCliente());
        UUID origen = unArea(sede, "UCI");
        UUID destino = unArea(sede, "Urgencias");
        UUID modelo = unModelo();
        UUID libre = unEquipoEn(origen, modelo);
        UUID enOrden = unEquipoEn(origen, modelo);
        UUID otroLibre = unEquipoEn(origen, modelo);
        unaOrdenCon(sede, enOrden);
        eventos.clear();

        pasar(destino, List.of(libre, enOrden, otroLibre))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trasladados.length()").value(2))
                .andExpect(jsonPath("$.trasladados[0]").value(libre.toString()))
                .andExpect(jsonPath("$.trasladados[1]").value(otroLibre.toString()))
                .andExpect(jsonPath("$.rechazados.length()").value(1))
                .andExpect(jsonPath("$.rechazados[0].idEquipo").value(enOrden.toString()))
                .andExpect(jsonPath("$.rechazados[0].codigo").value("ERR_EQUIPMENT_021"))
                .andExpect(jsonPath("$.rechazados[0].mensaje")
                        .value("The unit is in a work order that has not been executed"));

        assertThat(areaEnLaFila(enOrden)).isEqualTo(origen);
        assertThat(areaEnLaFila(libre)).isEqualTo(destino);
        assertThat(areaEnLaFila(otroLibre)).isEqualTo(destino);
        assertThat(trasladosPublicados()).containsExactly(libre, otroLibre);
    }

    @Test
    @DisplayName("una orden retirada ya no retiene a su equipo: se traslada")
    void ordenRetiradaNoRetiene() throws Exception {
        UUID sede = unaSedeDe(unCliente());
        UUID origen = unArea(sede, "UCI");
        UUID destino = unArea(sede, "Urgencias");
        UUID equipo = unEquipoEn(origen, unModelo());
        UUID orden = unaOrdenCon(sede, equipo);
        jdbcTemplate.update("UPDATE orden_trabajo SET b_estado_activo = false WHERE k_id_orden_trabajo = ?", orden);

        pasar(destino, List.of(equipo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trasladados[0]").value(equipo.toString()))
                .andExpect(jsonPath("$.rechazados.length()").value(0));

        assertThat(areaEnLaFila(equipo)).isEqualTo(destino);
    }

    // ------------------------------------------------------------------------
    // El tope de 500, en su borde
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("500 equipos pasan en una peticion, cada uno con su evento; con uno mas falla entero y nada se mueve")
    void topeDeQuinientosEnElBorde() throws Exception {
        UUID sede = unaSedeDe(unCliente());
        UUID origen = unArea(sede, "UCI");
        UUID destino = unArea(sede, "Urgencias");
        UUID modelo = unModelo();
        List<UUID> quinientos = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            quinientos.add(unEquipoEn(origen, modelo));
        }
        List<UUID> quinientosUno = new ArrayList<>(quinientos);
        quinientosUno.add(UUID.randomUUID());
        eventos.clear();

        pasar(destino, quinientosUno)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_007"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM equipo_cliente WHERE k_id_area_servicio = ?", Integer.class, origen))
                .isEqualTo(500);
        assertThat(trasladosPublicados()).isEmpty();

        pasar(destino, quinientos)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trasladados.length()").value(500))
                .andExpect(jsonPath("$.rechazados.length()").value(0));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM equipo_cliente WHERE k_id_area_servicio = ?", Integer.class, destino))
                .isEqualTo(500);
        assertThat(trasladosPublicados()).containsExactlyElementsOf(quinientos);
    }

    // ------------------------------------------------------------------------
    // Todos rechazados, y el mismo lote dos veces
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("un lote rechazado entero responde 200, no mueve nada y no publica nada")
    void todosRechazados() throws Exception {
        UUID sede = unaSedeDe(unCliente());
        UUID origen = unArea(sede, "UCI");
        UUID destino = unArea(sede, "Urgencias");
        UUID modelo = unModelo();
        UUID areaAjena = unArea(unaSedeDe(unCliente()), "UCI");
        UUID ajeno = unEquipoEn(areaAjena, modelo);
        UUID enOrden = unEquipoEn(origen, modelo);
        unaOrdenCon(sede, enOrden);
        UUID inventado = UUID.randomUUID();
        eventos.clear();

        pasar(destino, List.of(ajeno, enOrden, inventado))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trasladados.length()").value(0))
                .andExpect(jsonPath("$.rechazados.length()").value(3))
                .andExpect(jsonPath("$.rechazados[0].codigo").value("ERR_EQUIPMENT_010"))
                .andExpect(jsonPath("$.rechazados[1].codigo").value("ERR_EQUIPMENT_021"))
                .andExpect(jsonPath("$.rechazados[2].codigo").value("ERR_EQUIPMENT_006"))
                .andExpect(jsonPath("$.rechazados[2].idEquipo").value(inventado.toString()));

        assertThat(areaEnLaFila(ajeno)).isEqualTo(areaAjena);
        assertThat(areaEnLaFila(enOrden)).isEqualTo(origen);
        assertThat(trasladosPublicados()).isEmpty();
    }

    @Test
    @DisplayName("el mismo lote dos veces: la segunda los da por trasladados y no publica ningun evento")
    void mismoLoteDosVeces() throws Exception {
        UUID sede = unaSedeDe(unCliente());
        UUID origen = unArea(sede, "UCI");
        UUID destino = unArea(sede, "Urgencias");
        UUID modelo = unModelo();
        List<UUID> lote = List.of(unEquipoEn(origen, modelo), unEquipoEn(origen, modelo));
        eventos.clear();

        pasar(destino, lote).andExpect(status().isOk()).andExpect(jsonPath("$.trasladados.length()").value(2));
        assertThat(trasladosPublicados()).containsExactlyElementsOf(lote);
        eventos.clear();

        pasar(destino, lote)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trasladados.length()").value(2))
                .andExpect(jsonPath("$.rechazados.length()").value(0));
        assertThat(trasladosPublicados()).isEmpty();
        assertThat(areaEnLaFila(lote.get(0))).isEqualTo(destino);
        assertThat(areaEnLaFila(lote.get(1))).isEqualTo(destino);
    }

    // ------------------------------------------------------------------------
    // El area de destino: falla entera
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("un destino cerrado responde 400 ERR_EQUIPMENT_007 y uno inexistente 404 ERR_EQUIPMENT_009, sin mover nada")
    void destinoCerradoOInexistente() throws Exception {
        UUID sede = unaSedeDe(unCliente());
        UUID origen = unArea(sede, "UCI");
        UUID cerrada = unArea(sede, "Urgencias");
        UUID equipo = unEquipoEn(origen, unModelo());
        jdbcTemplate.update("UPDATE area_servicio SET b_estado_activo = false WHERE k_id_area_servicio = ?", cerrada);
        eventos.clear();

        pasar(cerrada, List.of(equipo))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_007"));
        pasar(UUID.randomUUID(), List.of(equipo))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_009"));

        assertThat(areaEnLaFila(equipo)).isEqualTo(origen);
        assertThat(trasladosPublicados()).isEmpty();
    }

    /**
     * El destino se mira antes que la lista: con los dos mal, responde el del destino. Toda otra prueba de la
     * lista usa un destino abierto y existente, de modo que intercambiar las dos comprobaciones sobrevivía.
     */
    @Test
    @DisplayName("el destino se comprueba antes que la lista: inexistente con lista vacia da 404, cerrado con 501 da el 400 del area")
    void destinoAntesQueLaLista() throws Exception {
        UUID sede = unaSedeDe(unCliente());
        UUID cerrada = unArea(sede, "Urgencias");
        jdbcTemplate.update("UPDATE area_servicio SET b_estado_activo = false WHERE k_id_area_servicio = ?", cerrada);
        List<UUID> quinientosUno = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            quinientosUno.add(UUID.randomUUID());
        }

        pasar(UUID.randomUUID(), List.of())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_009"));

        pasar(cerrada, quinientosUno)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_007"))
                .andExpect(jsonPath("$.details[0]").value(
                        "No se puede situar un equipo en un area de servicio cerrada: " + cerrada));
    }

    // ------------------------------------------------------------------------
    // R15 y R16 por el API: cerrar el area
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("cerrar con equipos responde 409 ERR_CLIENT_012; tras pasarlos, 204; y otra vez, 204")
    void cerrarPasarYCerrar() throws Exception {
        UUID sede = unaSedeDe(unCliente());
        UUID origen = unArea(sede, "UCI");
        UUID destino = unArea(sede, "Urgencias");
        UUID modelo = unModelo();
        List<UUID> lote = List.of(unEquipoEn(origen, modelo), unEquipoEn(origen, modelo));

        mockMvc.perform(delete("/v1/api/service-areas/" + origen))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_CLIENT_012"))
                .andExpect(jsonPath("$.message").value("The service area still has active equipment"));
        assertThat(abierta(origen)).isTrue();

        pasar(destino, lote).andExpect(status().isOk());

        mockMvc.perform(delete("/v1/api/service-areas/" + origen)).andExpect(status().isNoContent());
        assertThat(abierta(origen)).isFalse();
        mockMvc.perform(delete("/v1/api/service-areas/" + origen)).andExpect(status().isNoContent());
        mockMvc.perform(delete("/v1/api/service-areas/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ERR_CLIENT_003"));
    }

    @Test
    @DisplayName("un area con solo equipos dados de baja se cierra por el API")
    void soloDadosDeBajaSeCierraPorElApi() throws Exception {
        UUID area = unArea(unaSedeDe(unCliente()), "UCI");
        UUID equipo = unEquipoEn(area, unModelo());
        clientEquipmentServicePort.decommission(new DecommissionClientEquipmentCommand(equipo));

        mockMvc.perform(delete("/v1/api/service-areas/" + area)).andExpect(status().isNoContent());

        assertThat(abierta(area)).isFalse();
    }
}

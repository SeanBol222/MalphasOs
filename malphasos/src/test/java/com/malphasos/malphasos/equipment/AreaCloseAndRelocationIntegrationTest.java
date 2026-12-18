package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.client.application.ports.input.ServiceAreaServicePort;
import com.malphasos.malphasos.client.application.ports.output.ServiceAreaEquipmentPort;
import com.malphasos.malphasos.client.application.services.serviceArea.commands.CreateServiceAreaCommand;
import com.malphasos.malphasos.client.application.services.serviceArea.commands.DeactivateServiceAreaCommand;
import com.malphasos.malphasos.client.domain.exception.ServiceAreaWithEquipmentException;
import com.malphasos.malphasos.equipment.application.model.clientEquipment.RelocationOutcome;
import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.DecommissionClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RegisterClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RelocateManyClientEquipmentCommand;
import com.malphasos.malphasos.equipment.domain.brand.Brand;
import com.malphasos.malphasos.equipment.domain.equipment.Equipment;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.manufacturer.Manufacturer;
import com.malphasos.malphasos.equipment.domain.model.Model;
import com.malphasos.malphasos.equipment.infrastructure.output.BrandPersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.EquipmentPersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.EquipmentTypePersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.ManufacturerPersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.ModelPersistenceAdapter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Cerrar un área con equipos y pasar sus equipos a otra (2026-12-18), contra un PostgreSQL real: el puerto que
 * {@code client} declara y {@code equipment} implementa, el servicio de áreas preguntándole por él, y el traslado
 * por lote confirmando de verdad su transacción aunque rechace equipos por el camino.
 *
 * <p>Sin {@code @Transactional} en la clase, a propósito: cada caso de uso confirma su transacción como en la
 * aplicación. Por eso cada prueba borra, por identificador y en orden inverso, lo que insertó: vaciar tablas
 * compartidas tumbaba a otras clases según el orden en que Surefire las corriera.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AreaCloseAndRelocationIntegrationTest {

    @Autowired private ServiceAreaServicePort serviceAreaServicePort;
    @Autowired private ClientEquipmentServicePort clientEquipmentServicePort;
    @Autowired private ServiceAreaEquipmentPort serviceAreaEquipmentPort;
    @Autowired private ManufacturerPersistenceAdapter manufacturerAdapter;
    @Autowired private BrandPersistenceAdapter brandAdapter;
    @Autowired private EquipmentTypePersistenceAdapter equipmentTypeAdapter;
    @Autowired private EquipmentPersistenceAdapter equipmentAdapter;
    @Autowired private ModelPersistenceAdapter modelAdapter;
    @Autowired private JdbcTemplate jdbcTemplate;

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

    private String unico() {
        return String.valueOf(System.nanoTime());
    }

    private UUID unCliente() {
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO cliente (k_id_cliente, k_documento, n_tipo_identificacion, n_razon_social)
                VALUES (?, ?, 'NIT_juridico', 'Clinica de Prueba')
                """,
                cliente, String.valueOf(System.nanoTime() % 10_000_000_000L));
        clientes.add(cliente);

        return cliente;
    }

    /** Una sede nueva del cliente, con su propia ciudad y su propio país. */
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

    private boolean abierta(UUID area) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT b_estado_activo FROM area_servicio WHERE k_id_area_servicio = ?", Boolean.class, area));
    }

    // ------------------------------------------------------------------------
    // El puerto: una consulta exists sobre equipo_cliente
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("el puerto dice que un area con un equipo vigente tiene equipos, y que otra vacia no")
    void puertoConYSinEquipos() {
        UUID sede = unaSedeDe(unCliente());
        UUID conEquipo = unArea(sede, "UCI");
        UUID vacia = unArea(sede, "Urgencias");
        unEquipoEn(conEquipo, unModelo());

        assertThat(serviceAreaEquipmentPort.hasActiveEquipment(conEquipo)).isTrue();
        assertThat(serviceAreaEquipmentPort.hasActiveEquipment(vacia)).isFalse();
        assertThat(serviceAreaEquipmentPort.hasActiveEquipment(UUID.randomUUID())).isFalse();
    }

    @Test
    @DisplayName("el puerto no cuenta los equipos dados de baja")
    void puertoSinContarLosDadosDeBaja() {
        UUID area = unArea(unaSedeDe(unCliente()), "UCI");
        UUID equipo = unEquipoEn(area, unModelo());

        clientEquipmentServicePort.decommission(new DecommissionClientEquipmentCommand(equipo));

        assertThat(serviceAreaEquipmentPort.hasActiveEquipment(area)).isFalse();
    }

    // ------------------------------------------------------------------------
    // Cerrar el area, de punta a punta
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("un area con un equipo vigente no se cierra, y en la fila sigue abierta")
    void conEquipoNoSeCierra() {
        UUID area = unArea(unaSedeDe(unCliente()), "UCI");
        unEquipoEn(area, unModelo());

        assertThatThrownBy(() -> serviceAreaServicePort.deactivate(new DeactivateServiceAreaCommand(area)))
                .isInstanceOf(ServiceAreaWithEquipmentException.class);

        assertThat(abierta(area)).isTrue();
    }

    @Test
    @DisplayName("un area con solo equipos dados de baja se cierra")
    void conSoloDadosDeBajaSeCierra() {
        UUID area = unArea(unaSedeDe(unCliente()), "UCI");
        UUID equipo = unEquipoEn(area, unModelo());
        clientEquipmentServicePort.decommission(new DecommissionClientEquipmentCommand(equipo));

        serviceAreaServicePort.deactivate(new DeactivateServiceAreaCommand(area));

        assertThat(abierta(area)).isFalse();
    }

    @Test
    @DisplayName("un area cerrada antes de la regla, con equipos dentro, se vuelve a cerrar sin conflicto")
    void yaCerradaConEquiposNoResponde409() {
        UUID area = unArea(unaSedeDe(unCliente()), "UCI");
        unEquipoEn(area, unModelo());
        // Como las que hay en desarrollo: cerradas cuando la regla no existia, con sus equipos dentro.
        jdbcTemplate.update("UPDATE area_servicio SET b_estado_activo = false WHERE k_id_area_servicio = ?", area);

        serviceAreaServicePort.deactivate(new DeactivateServiceAreaCommand(area));

        assertThat(abierta(area)).isFalse();
    }

    // ------------------------------------------------------------------------
    // Pasar equipos a otra area, de punta a punta
    // ------------------------------------------------------------------------

    private UUID areaEnLaFila(UUID equipo) {
        return jdbcTemplate.queryForObject(
                "SELECT k_id_area_servicio FROM equipo_cliente WHERE k_id_equipo_cliente = ?", UUID.class, equipo);
    }

    /**
     * Lo que los dobles no ven: que rechazar a uno dentro de la transacción no la marca para deshacerse. Si un
     * rechazo cruzara un proxy transaccional, el lote entero se desharía al confirmar y los trasladados volverían
     * a su área.
     */
    @Test
    @DisplayName("un lote con rechazados confirma a los que pasan, que quedan en el area nueva de otra sede")
    void loteConRechazadosConfirmaLosQuePasan() {
        UUID cliente = unCliente();
        UUID origen = unArea(unaSedeDe(cliente), "UCI");
        UUID destino = unArea(unaSedeDe(cliente), "Urgencias");
        UUID areaAjena = unArea(unaSedeDe(unCliente()), "UCI");
        UUID modelo = unModelo();
        UUID uno = unEquipoEn(origen, modelo);
        UUID dos = unEquipoEn(origen, modelo);
        UUID ajeno = unEquipoEn(areaAjena, modelo);
        UUID noExiste = UUID.randomUUID();

        RelocationOutcome resultado = clientEquipmentServicePort.relocateMany(
                new RelocateManyClientEquipmentCommand(List.of(uno, ajeno, noExiste, dos), destino));

        assertThat(resultado.trasladados()).containsExactly(uno, dos);
        assertThat(resultado.rechazados()).containsExactly(
                new RelocationOutcome.Rejection(ajeno, RelocationOutcome.Reason.CROSS_CLIENT),
                new RelocationOutcome.Rejection(noExiste, RelocationOutcome.Reason.NOT_FOUND));
        assertThat(areaEnLaFila(uno)).isEqualTo(destino);
        assertThat(areaEnLaFila(dos)).isEqualTo(destino);
        assertThat(areaEnLaFila(ajeno)).isEqualTo(areaAjena);
    }

    @Test
    @DisplayName("pasar todos los equipos a otra area deja cerrar la de origen")
    void pasarYCerrar() {
        UUID sede = unaSedeDe(unCliente());
        UUID origen = unArea(sede, "UCI");
        UUID destino = unArea(sede, "Urgencias");
        UUID modelo = unModelo();
        List<UUID> ids = List.of(unEquipoEn(origen, modelo), unEquipoEn(origen, modelo));

        assertThatThrownBy(() -> serviceAreaServicePort.deactivate(new DeactivateServiceAreaCommand(origen)))
                .isInstanceOf(ServiceAreaWithEquipmentException.class);

        clientEquipmentServicePort.relocateMany(new RelocateManyClientEquipmentCommand(ids, destino));
        serviceAreaServicePort.deactivate(new DeactivateServiceAreaCommand(origen));

        assertThat(abierta(origen)).isFalse();
        assertThat(serviceAreaEquipmentPort.hasActiveEquipment(destino)).isTrue();
    }

    @Test
    @DisplayName("los equipos de un area cerrada antes de la regla se pasan a una abierta")
    void desdeUnAreaCerrada() {
        UUID sede = unaSedeDe(unCliente());
        UUID origen = unArea(sede, "UCI");
        UUID destino = unArea(sede, "Urgencias");
        UUID equipo = unEquipoEn(origen, unModelo());
        jdbcTemplate.update("UPDATE area_servicio SET b_estado_activo = false WHERE k_id_area_servicio = ?", origen);

        RelocationOutcome resultado = clientEquipmentServicePort.relocateMany(
                new RelocateManyClientEquipmentCommand(List.of(equipo), destino));

        assertThat(resultado.trasladados()).containsExactly(equipo);
        assertThat(areaEnLaFila(equipo)).isEqualTo(destino);
    }
}

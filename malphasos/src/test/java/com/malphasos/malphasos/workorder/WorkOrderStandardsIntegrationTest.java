package com.malphasos.malphasos.workorder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.CalibrationTemplatePersistencePort;
import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationParameterStandardsCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.report.application.ports.input.ServiceReportServicePort;
import com.malphasos.malphasos.report.application.ports.output.ServiceReportPersistencePort;
import com.malphasos.malphasos.report.application.services.serviceReport.WorkOrderStandardsDistributor;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.UseReferenceStandardCommand;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationStandard;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.workorder.application.model.WorkOrderStandardsOffer;
import com.malphasos.malphasos.workorder.application.model.WorkOrderStandardsOffer.CatalogOffer;
import com.malphasos.malphasos.workorder.application.model.WorkOrderStandardsOffer.ParameterOffer;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderServicePort;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderStandardsServicePort;
import com.malphasos.malphasos.workorder.application.services.workOrder.commands.AddEquipmentToWorkOrderCommand;
import com.malphasos.malphasos.workorder.application.services.workOrder.commands.RemoveEquipmentFromWorkOrderCommand;
import com.malphasos.malphasos.workorder.application.services.workOrderStandards.WorkOrderStandardsCatalog;
import com.malphasos.malphasos.workorder.application.services.workOrderStandards.commands.AssignWorkOrderStandardsCommand;
import com.malphasos.malphasos.workorder.domain.workOrderStandards.WorkOrderStandards;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Los patrones de la orden de extremo a extremo (V60), contra la base real: la orden los elige por tipo, pone
 * sola el único vigente, y cada cambio llega a los borradores de ese tipo, marcado, sin tocar lo que el
 * ingeniero puso a mano. Las pruebas de los servicios usan dobles; esta dice que las piezas encajan.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Sql(
        statements = {
            "DELETE FROM patron_orden_trabajo",
            "DELETE FROM patron_verificacion",
            "DELETE FROM patron_parametro_calibracion",
            "DELETE FROM incertidumbre_patron",
            "DELETE FROM punto_calibracion",
            "DELETE FROM prueba_calibracion",
            "DELETE FROM parametro_calibracion",
            "DELETE FROM tipo_equipo_calibracion",
            "DELETE FROM plantilla_calibracion",
            "DELETE FROM reporte_servicio",
            "DELETE FROM orden_trabajo",
            "DELETE FROM equipo_cliente",
            "DELETE FROM modelo",
            "DELETE FROM equipo",
            "DELETE FROM fabricante",
            "DELETE FROM marca",
            "DELETE FROM lectura_certificado",
            "DELETE FROM certificado_anterior_patron",
            "DELETE FROM equipo_patron",
            "DELETE FROM archivo_certificado",
            "DELETE FROM verificacion_tipo_equipo",
            "DELETE FROM protocolo_tipo_equipo",
            "DELETE FROM tipo_equipo",
            "DELETE FROM area_servicio",
            "DELETE FROM sede",
            "DELETE FROM cliente"
        },
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class WorkOrderStandardsIntegrationTest {

    @Autowired private WorkOrderServicePort ordenes;
    @Autowired private WorkOrderStandardsServicePort patronesDeLaOrden;
    @Autowired private ServiceReportServicePort reportes;
    @Autowired private ServiceReportPersistencePort almacenDeReportes;
    @Autowired private ClientEquipmentServicePort equipos;
    /**
     * Por el almacén y no por el servicio: desde V75 el servicio solo admite unidades de la familia —masa, o
     * temperatura y humedad—, y esta prueba usa la presión y la frecuencia de un monitor. Lo que prueba es el reparto
     * de la orden, que no depende de la familia.
     */
    @Autowired private CalibrationTemplatePersistencePort plantillas;
    @Autowired private CalibrationParameterStandardsServicePort patronesDeParametro;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID area;
    private UUID orden;

    /** Un monitor con presión y frecuencia; una balanza con masa. */
    private UUID monitor;
    private UUID presion;
    private UUID frecuencia;
    private UUID balanza;

    private UUID monitorUno;
    private UUID monitorDos;
    private UUID balanzaUno;

    /** El simulador vale para presión y frecuencia, el manómetro solo para presión, las pesas para la balanza. */
    private UUID simulador;
    private UUID manometro;
    private UUID pesas;

    private String unico() {
        return String.format("%010d", Math.floorMod(System.nanoTime(), 10_000_000_000L));
    }

    @BeforeEach
    void unaOrdenEnEjecucion() {
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO cliente (k_id_cliente, k_documento, n_tipo_identificacion, n_razon_social) VALUES (?, ?, 'NIT_juridico', ?)",
                cliente, unico(), "Cliente " + unico());
        UUID pais = UUID.randomUUID();
        UUID ciudad = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO pais (k_id_pais, k_codigo_iso, n_nombre_pais) VALUES (?, ?, ?)",
                pais, CodigoIsoLibre.en(jdbcTemplate), "Pais " + unico());
        jdbcTemplate.update("INSERT INTO ciudad (k_id_ciudad, n_nombre_ciudad, k_id_pais) VALUES (?, ?, ?)",
                ciudad, "Ciudad " + unico(), pais);
        UUID sede = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero, k_id_cliente, k_id_ciudad) VALUES (?, ?, '1', '2', '3', ?, ?)",
                sede, "Sede " + unico(), cliente, ciudad);
        area = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede) VALUES (?, ?, ?)",
                area, "Area " + unico(), sede);

        monitor = unTipo();
        presion = unaVerificacion(monitor, "mmHg");
        frecuencia = unaVerificacion(monitor, "lpm");
        balanza = unTipo();
        UUID masa = unaVerificacion(balanza, "kg");

        UUID modeloMonitor = unModelo(monitor);
        UUID modeloBalanza = unModelo(balanza);
        monitorUno = unaUnidad(modeloMonitor);
        monitorDos = unaUnidad(modeloMonitor);
        balanzaUno = unaUnidad(modeloBalanza);

        simulador = unPatron();
        manometro = unPatron();
        pesas = unPatron();
        jdbcTemplate.update("INSERT INTO patron_verificacion VALUES (?, ?), (?, ?), (?, ?), (?, ?)",
                presion, simulador, presion, manometro, frecuencia, simulador, masa, pesas);

        orden = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO orden_trabajo (k_id_orden_trabajo, k_id_sede, f_fecha_mantenimiento,
                                           n_periodicidad, t_tipo_servicio, t_estado_ejecucion)
                VALUES (?, ?, ?, NULL, 'CORRECTIVO', 'EN_EJECUCION')
                """,
                orden, sede, LocalDate.now());
    }

    private UUID unTipo() {
        UUID tipo = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,
                                         t_recomendaciones_cuidado, t_tecnologia_predominante)
                VALUES (?, ?, 'Definicion', 'Cuidados', 'Electronica')
                """,
                tipo, "Tipo " + unico());
        return tipo;
    }

    private UUID unaVerificacion(UUID tipo, String simbolo) {
        UUID verificacion = UUID.randomUUID();
        int filas = jdbcTemplate.update(
                """
                INSERT INTO verificacion_tipo_equipo (k_id_verificacion, k_id_tipo_equipo, k_id_unidad_medida,
                                                      n_modalidad_verificacion)
                SELECT ?, ?, k_id_unidad_medida, 'patron_equipo_variable'
                FROM unidad_medida WHERE n_simbolo_unidad = ?
                """,
                verificacion, tipo, simbolo);
        assertThat(filas).describedAs("la unidad " + simbolo + " esta sembrada").isEqualTo(1);
        return verificacion;
    }

    private UUID unModelo(UUID tipo) {
        UUID marca = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO marca (k_id_marca, n_nombre_marca) VALUES (?, ?)", marca, "Marca " + unico());
        UUID equipo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO equipo (k_id_equipo, k_id_tipo_equipo, k_id_marca) VALUES (?, ?, ?)",
                equipo, tipo, marca);
        UUID fabricante = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO fabricante (k_id_fabricante, n_nombre_fabricante) VALUES (?, ?)",
                fabricante, "Fabricante " + unico());
        UUID modelo = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO modelo (k_id_modelo, n_nombre_modelo, k_id_fabricante, k_id_equipo) VALUES (?, ?, ?, ?)",
                modelo, "Modelo " + unico(), fabricante, equipo);
        return modelo;
    }

    private UUID unaUnidad(UUID modelo) {
        UUID unidad = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo, k_id_area_servicio) VALUES (?, ?, ?, ?)",
                unidad, "Serie-" + unico(), modelo, area);
        return unidad;
    }

    private UUID unPatron() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO equipo_patron (k_id_equipo_patron, n_nombre, k_serie, n_certificado,
                                           f_vencimiento_certificado)
                VALUES (?, 'Patron', ?, 'C-1', ?)
                """,
                id, "P-" + unico(), LocalDate.now().plusYears(1));
        return id;
    }

    private void anadir(UUID unidad) {
        ordenes.addEquipment(new AddEquipmentToWorkOrderCommand(orden, unidad));
    }

    private ServiceReport borradorDe(UUID unidad) {
        return almacenDeReportes.findActiveByWorkOrderAndEquipment(orden, unidad).orElseThrow();
    }

    private Set<UUID> patronesEnLaOrden(UUID tipo) {
        return Set.copyOf(jdbcTemplate.queryForList(
                "SELECT k_id_equipo_patron FROM patron_orden_trabajo WHERE k_id_orden_trabajo = ? AND k_id_tipo_equipo = ?",
                UUID.class, orden, tipo));
    }

    @Test
    @DisplayName("el tipo de varios equipos sale en una consulta, sin los que no existen")
    void losTiposDeVariosEquipos() {
        UUID inventado = UUID.randomUUID();

        assertThat(equipos.equipmentTypesOf(List.of(monitorUno, balanzaUno, inventado)))
                .isEqualTo(Map.of(monitorUno, monitor, balanzaUno, balanza));
        assertThat(equipos.equipmentTypesOf(List.of())).isEmpty();
    }

    @Test
    @DisplayName("con un solo patron vigente la orden lo pone sola y llega al borrador; con dos, no elige")
    void elUnicoVigente() {
        anadir(balanzaUno);
        anadir(monitorUno);

        assertThat(patronesEnLaOrden(balanza)).containsExactly(pesas);
        assertThat(borradorDe(balanzaUno).patronesActivos())
                .extracting(VerificationStandard::idEquipoPatron, VerificationStandard::desdeOrden)
                .containsExactly(tuple(pesas, true));

        assertThat(patronesEnLaOrden(monitor)).isEmpty();
        assertThat(borradorDe(monitorUno).patronesActivos()).isEmpty();
    }

    @Test
    @DisplayName("cambiarlos llega a los borradores del tipo, a su verificacion, y deja lo puesto a mano")
    void cambiarlosLlegaALosBorradores() {
        anadir(monitorUno);
        anadir(monitorDos);
        anadir(balanzaUno);
        reportes.useReferenceStandard(new UseReferenceStandardCommand(borradorDe(monitorUno).getId(), presion, manometro));

        patronesDeLaOrden.assign(new AssignWorkOrderStandardsCommand(orden, monitor, List.of(simulador, manometro)));

        assertThat(borradorDe(monitorUno).patronesActivos())
                .extracting(VerificationStandard::idVerificacion, VerificationStandard::idEquipoPatron,
                        VerificationStandard::desdeOrden)
                .containsExactlyInAnyOrder(
                        tuple(presion, manometro, false),
                        tuple(presion, simulador, true),
                        tuple(frecuencia, simulador, true));
        assertThat(borradorDe(monitorDos).patronesActivos())
                .extracting(VerificationStandard::idVerificacion, VerificationStandard::idEquipoPatron)
                .containsExactlyInAnyOrder(
                        tuple(presion, manometro), tuple(presion, simulador), tuple(frecuencia, simulador));
        // La balanza es de otro tipo: lo del monitor no le llega.
        assertThat(borradorDe(balanzaUno).patronesActivos())
                .extracting(VerificationStandard::idEquipoPatron).containsExactly(pesas);

        patronesDeLaOrden.assign(new AssignWorkOrderStandardsCommand(orden, monitor, List.of()));

        assertThat(borradorDe(monitorUno).patronesActivos())
                .extracting(VerificationStandard::idVerificacion, VerificationStandard::idEquipoPatron)
                .containsExactly(tuple(presion, manometro));
        assertThat(borradorDe(monitorDos).patronesActivos()).isEmpty();
    }

    @Test
    @DisplayName("un reporte cerrado del tipo no recibe nada: cuenta lo que se uso")
    void unCerradoNoSeToca() {
        anadir(monitorUno);
        UUID cerrado = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo, k_id_equipo_cliente,
                                              t_estado_reporte, t_resultado, f_finalizado)
                VALUES (?, ?, ?, 'FINALIZADO', 'OPERATIVO', now())
                """,
                cerrado, orden, monitorDos);

        patronesDeLaOrden.assign(new AssignWorkOrderStandardsCommand(orden, monitor, List.of(simulador)));

        assertThat(borradorDe(monitorUno).patronesActivos()).hasSize(2);
        assertThat(borradorDe(monitorDos).patronesActivos()).isEmpty();
    }

    @Test
    @DisplayName("se leen uno por tipo de la orden, y con el ultimo equipo de un tipo salen sus patrones")
    void leerlosYSoltarlos() {
        anadir(monitorUno);
        anadir(balanzaUno);

        assertThat(patronesDeLaOrden.standardsWithAdmittedOf(orden, ReadScope.unrestricted()))
                .extracting(WorkOrderStandardsOffer::patrones)
                .extracting(WorkOrderStandards::getIdTipoEquipo, WorkOrderStandards::getPatrones)
                .containsExactlyInAnyOrder(tuple(monitor, Set.of()), tuple(balanza, Set.of(pesas)));

        ordenes.removeEquipment(new RemoveEquipmentFromWorkOrderCommand(orden, balanzaUno));

        assertThat(patronesEnLaOrden(balanza)).isEmpty();
        assertThat(patronesDeLaOrden.standardsWithAdmittedOf(orden, ReadScope.unrestricted()))
                .extracting(oferta -> oferta.patrones().getIdTipoEquipo()).containsExactly(monitor);
    }

    // --- Una orden de calibracion (2026-12-11) ---

    private UUID unidad(String simbolo) {
        return jdbcTemplate.queryForObject(
                "SELECT k_id_unidad_medida FROM unidad_medida WHERE n_simbolo_unidad = ?", UUID.class, simbolo);
    }

    private ParameterDraft parametro(String nombre, UUID unidad) {
        return new ParameterDraft(null, nombre, unidad, false, List.of(new TestDraft(CalibrationShape.EXACTITUD, 1,
                null, List.of(new PointDraft(new BigDecimal("100"), null, new BigDecimal("3"), false)))));
    }

    /**
     * La orden pasa a ser de calibracion, y el monitor declara su plantilla: la presion en mmHg admite el simulador
     * —con U en mmHg— y el manometro —sin U—; la frecuencia, en lpm, no admite ninguno. Los dos patrones siguen
     * admitidos en las verificaciones del monitor y vigentes, de modo que con la regla de antes eran dos y no se
     * ponia ninguno.
     */
    /** La calibración del monitor, que nace con {@link #unaOrdenDeCalibracionConPlantilla()}. */
    private UUID calibracion;

    private List<CalibrationParameter> unaOrdenDeCalibracionConPlantilla() {
        jdbcTemplate.update(
                "UPDATE orden_trabajo SET t_tipo_servicio = 'CALIBRACION', n_periodicidad = 'ANUAL' WHERE k_id_orden_trabajo = ?",
                orden);
        UUID mmHg = unidad("mmHg");
        CalibrationTemplate plantilla = CalibrationTemplate.create("Monitor de signos vitales",
                CalibrationFamily.TERMOMETRIA, "Comparacion directa", List.of(parametro("Presion no invasiva", mmHg),
                        parametro("Frecuencia cardiaca", unidad("lpm"))));
        plantilla.assignTypes(List.of(monitor));
        plantillas.save(plantilla);
        calibracion = plantillas.saveAssociation(plantilla).getId();
        List<CalibrationParameter> parametros = plantilla.getParametros();
        patronesDeParametro.assign(new AssignCalibrationParameterStandardsCommand(
                calibracion, parametros.getFirst().id(), List.of(simulador, manometro)));
        jdbcTemplate.update("INSERT INTO incertidumbre_patron (k_id_equipo_patron, k_id_unidad_medida,"
                + " d_incertidumbre, d_factor_cobertura) VALUES (?, ?, 0.5, 2)", simulador, mmHg);

        return parametros;
    }

    @Test
    @DisplayName("en una orden de calibracion la orden pone sola el unico patron que llega a un parametro, y llega")
    void elUnicoQueLlegaEnUnaCalibracion() {
        List<CalibrationParameter> parametros = unaOrdenDeCalibracionConPlantilla();

        anadir(monitorUno);

        assertThat(patronesEnLaOrden(monitor)).containsExactly(simulador);
        ParameterRecord presion = borradorDe(monitorUno).getCalibracion().parametros().stream()
                .filter(registro -> registro.idParametro().equals(parametros.getFirst().id()))
                .findFirst().orElseThrow();
        assertThat(presion.patrones())
                .extracting(CalibrationStandardCopy::id, CalibrationStandardCopy::desdeOrden)
                .containsExactly(tuple(simulador, true));
    }

    @Test
    @DisplayName("en una orden de calibracion cada tipo con plantilla trae sus parametros, y el que no la tiene ninguno")
    void losParametrosDeCadaTipo() {
        List<CalibrationParameter> parametros = unaOrdenDeCalibracionConPlantilla();
        anadir(monitorUno);
        anadir(balanzaUno);

        List<WorkOrderStandardsOffer> ofertas = patronesDeLaOrden.standardsWithAdmittedOf(orden, ReadScope.unrestricted());

        assertThat(ofertas).filteredOn(oferta -> oferta.patrones().getIdTipoEquipo().equals(monitor)).singleElement()
                .satisfies(oferta -> assertThat(oferta.catalogo().parametros())
                        .extracting(ParameterOffer::idParametro, ParameterOffer::nombre, ParameterOffer::unidad,
                                ParameterOffer::admitidos)
                        .containsExactly(
                                tuple(parametros.get(0).id(), "Presion no invasiva", "mmHg", Set.of(simulador, manometro)),
                                tuple(parametros.get(1).id(), "Frecuencia cardiaca", "lpm", Set.of())));
        assertThat(ofertas).filteredOn(oferta -> oferta.patrones().getIdTipoEquipo().equals(balanza)).singleElement()
                .satisfies(oferta -> assertThat(oferta.catalogo().parametros()).isEmpty());
        // La misma lectura para un solo tipo, la que responde el PATCH.
        assertThat(patronesDeLaOrden.offerFor(orden, monitor, ReadScope.unrestricted()).parametros())
                .extracting(ParameterOffer::idParametro)
                .containsExactly(parametros.get(0).id(), parametros.get(1).id());
    }

    private UUID clienteDeLaOrden() {
        return jdbcTemplate.queryForObject(
                "SELECT s.k_id_cliente FROM orden_trabajo o JOIN sede s USING (k_id_sede) WHERE o.k_id_orden_trabajo = ?",
                UUID.class, orden);
    }

    @Test
    @DisplayName("los parametros de una orden de calibracion los ve su cliente, y la de otro cliente no existe para el")
    void losParametrosBajoElAlcanceDelCliente() {
        unaOrdenDeCalibracionConPlantilla();
        anadir(monitorUno);

        assertThat(patronesDeLaOrden.standardsWithAdmittedOf(orden, ReadScope.ofClients(Set.of(clienteDeLaOrden()))))
                .singleElement()
                .satisfies(oferta -> assertThat(oferta.catalogo().parametros()).hasSize(2));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> patronesDeLaOrden.standardsWithAdmittedOf(
                        orden, ReadScope.ofClients(Set.of(UUID.randomUUID()))))
                .isInstanceOf(com.malphasos.malphasos.workorder.domain.exception.WorkOrderNotFoundException.class);
    }

    @Test
    @DisplayName("quitar todos los patrones de un tipo que se calibra deja sus parametros en la respuesta")
    void quitarlosTodosDejaLosParametros() {
        List<CalibrationParameter> parametros = unaOrdenDeCalibracionConPlantilla();
        anadir(monitorUno);
        assertThat(patronesEnLaOrden(monitor)).containsExactly(simulador);

        WorkOrderStandards asignados =
                patronesDeLaOrden.assign(new AssignWorkOrderStandardsCommand(orden, monitor, List.of()));
        CatalogOffer oferta = patronesDeLaOrden.offerFor(orden, monitor, ReadScope.unrestricted());

        assertThat(asignados.getPatrones()).isEmpty();
        assertThat(patronesEnLaOrden(monitor)).isEmpty();
        assertThat(oferta.parametros())
                .extracting(ParameterOffer::idParametro, ParameterOffer::admitidos)
                .containsExactly(tuple(parametros.get(0).id(), Set.of(simulador, manometro)),
                        tuple(parametros.get(1).id(), Set.of()));
    }

    @Test
    @DisplayName("un parametro retirado de la plantilla conserva sus patrones en la base, pero ni sale ni cuenta para"
            + " poner solo el unico que llega")
    void unParametroRetiradoNoCuenta() {
        List<CalibrationParameter> parametros = unaOrdenDeCalibracionConPlantilla();
        UUID lpm = unidad("lpm");
        // El manometro llega a la frecuencia: con U en lpm y admitido en ella. Con la frecuencia viva serian dos.
        patronesDeParametro.assign(new AssignCalibrationParameterStandardsCommand(
                calibracion, parametros.get(1).id(), List.of(manometro)));
        jdbcTemplate.update("INSERT INTO incertidumbre_patron (k_id_equipo_patron, k_id_unidad_medida,"
                + " d_incertidumbre, d_factor_cobertura) VALUES (?, ?, 0.5, 2)", manometro, lpm);
        // Se redeclara solo con la presion: la frecuencia queda retirada, y su enlace con el manometro se queda.
        CalibrationParameter presionDeLaPlantilla = parametros.getFirst();
        CalibrationTemplate guardada = plantillas.findById(calibracion).orElseThrow();
        guardada.declare(guardada.getNombre(), "Comparacion directa", List.of(
                new ParameterDraft(presionDeLaPlantilla.id(), presionDeLaPlantilla.nombre(),
                        presionDeLaPlantilla.idUnidad(), false, parametro("x", unidad("mmHg")).pruebas())));
        plantillas.save(guardada);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM patron_parametro_calibracion WHERE k_id_parametro_calibracion = ?",
                        Integer.class, parametros.get(1).id()))
                .describedAs("el enlace del parametro retirado sigue en la base")
                .isEqualTo(1);

        anadir(monitorUno);

        assertThat(patronesEnLaOrden(monitor)).containsExactly(simulador);
        assertThat(patronesDeLaOrden.offerFor(orden, monitor, ReadScope.unrestricted()).parametros())
                .extracting(ParameterOffer::idParametro)
                .containsExactly(presionDeLaPlantilla.id());
    }

    @Test
    @DisplayName("un parametro cuya unidad se retiro del catalogo sale igual, con el simbolo de esa unidad")
    void unaUnidadRetiradaSaleConSuSimbolo() {
        unaOrdenDeCalibracionConPlantilla();
        anadir(monitorUno);
        UUID lpm = unidad("lpm");

        jdbcTemplate.update("UPDATE unidad_medida SET b_estado_activo = false WHERE k_id_unidad_medida = ?", lpm);
        try {
            assertThat(patronesDeLaOrden.offerFor(orden, monitor, ReadScope.unrestricted()).parametros())
                    .extracting(ParameterOffer::nombre, ParameterOffer::idUnidad, ParameterOffer::unidad)
                    .containsExactly(tuple("Presion no invasiva", unidad("mmHg"), "mmHg"),
                            tuple("Frecuencia cardiaca", lpm, "lpm"));
        } finally {
            // La unidad es del catalogo sembrado y la comparten las demas clases: se devuelve como estaba.
            jdbcTemplate.update("UPDATE unidad_medida SET b_estado_activo = true WHERE k_id_unidad_medida = ?", lpm);
        }
    }

    @Test
    @DisplayName("el catalogo de patrones de la orden y el reparto a los reportes deciden la vigencia con el reloj"
            + " de la aplicacion, el mismo bean que el cierre del reporte")
    void elRelojEsElDeLaAplicacion(
            @Autowired Clock relojDeLaAplicacion,
            @Autowired WorkOrderStandardsCatalog catalogo,
            @Autowired WorkOrderStandardsDistributor reparto) {
        // Con su propio reloj una prueba de integracion no podria fijar el dia: el bean si se puede sustituir.
        assertThat(ReflectionTestUtils.getField(catalogo, "reloj")).isSameAs(relojDeLaAplicacion);
        assertThat(ReflectionTestUtils.getField(reparto, "reloj")).isSameAs(relojDeLaAplicacion);
    }
}

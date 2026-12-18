package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.application.model.lifeSheet.LifeSheet;
import com.malphasos.malphasos.equipment.application.ports.input.InterventionServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.LifeSheetServicePort;
import com.malphasos.malphasos.equipment.domain.exception.ClientEquipmentNotFoundException;
import com.malphasos.malphasos.equipment.domain.intervention.Intervention;
import com.malphasos.malphasos.equipment.domain.intervention.InterventionResult;
import com.malphasos.malphasos.equipment.domain.intervention.InterventionType;
import com.malphasos.malphasos.equipment.domain.model.RiskClass;
import com.malphasos.malphasos.report.application.model.ReportDocumentView;
import com.malphasos.malphasos.report.application.ports.input.ServiceReportServicePort;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.ReplaceServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.FillServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.FinishServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordIntakeCommand;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

/**
 * Cerrar un reporte escribe el historial, y nadie se lo pide.
 *
 * <p><b>Es la prueba de RF-26</b>, y por eso va de extremo a extremo contra un PostgreSQL real y no
 * con dobles: lo que el requisito exige —«no se requiere acción manual para actualizar el
 * historial»— no se puede demostrar con un mock del oyente, porque lo que hay que demostrar es
 * justamente que el oyente <b>se entera solo</b>. Aquí se cierra el reporte por la puerta del
 * servicio, igual que lo haría el API, y después se mira la hoja de vida del equipo.
 *
 * <p>También fija la <b>atomicidad</b>: el oyente corre dentro de la transacción del cierre, así que
 * si el historial no se pudiera escribir, el reporte no quedaría cerrado. No hay estado intermedio en
 * el que un reporte esté cerrado y su hoja de vida vacía.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Sql(
        statements = {
            "DELETE FROM reporte_servicio",
            "DELETE FROM orden_trabajo",
            "DELETE FROM equipo_cliente",
            "DELETE FROM modelo",
            "DELETE FROM equipo",
            "DELETE FROM fabricante",
            "DELETE FROM marca",
            "DELETE FROM protocolo_tipo_equipo WHERE k_id_protocolo IN (SELECT k_id_protocolo FROM protocolo WHERE n_clave LIKE 'hv prueba %')",
            "DELETE FROM protocolo WHERE n_clave LIKE 'hv prueba %'",
            "DELETE FROM tipo_equipo",
            "DELETE FROM supervisor_cliente",
            "DELETE FROM area_servicio",
            "DELETE FROM sede",
            "DELETE FROM correo_cliente",
            "DELETE FROM telefono_cliente",
            "DELETE FROM cliente",
            "DELETE FROM persona WHERE (n_primer_nombre, n_primer_apellido) IN (('Carla', 'Ruiz'), ('Ana', 'Mora'))"
        },
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class InterventionRecordingIntegrationTest {

    @Autowired private ServiceReportServicePort serviceReportServicePort;
    @Autowired private InterventionServicePort interventionServicePort;
    @Autowired private LifeSheetServicePort lifeSheetServicePort;
    @Autowired private JdbcTemplate jdbcTemplate;

    private String unico() {
        return String.format("%010d", Math.floorMod(System.nanoTime(), 10_000_000_000L));
    }

    /** Toda la cadena hasta un reporte en borrador, por SQL para no depender de seis servicios. */
    private Contexto unBorrador(String tipoServicio) {
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO cliente (k_id_cliente, k_documento, n_tipo_identificacion, n_razon_social)
                VALUES (?, ?, 'NIT_juridico', 'Hospital Central')
                """,
                cliente, unico());

        UUID pais = UUID.randomUUID();
        UUID ciudad = UUID.randomUUID();
        long n = System.nanoTime();
        String iso = CodigoIsoLibre.en(jdbcTemplate);
        jdbcTemplate.update(
                "INSERT INTO pais (k_id_pais, k_codigo_iso, n_nombre_pais) VALUES (?, ?, ?)",
                pais, iso, "Pais " + n);
        jdbcTemplate.update(
                "INSERT INTO ciudad (k_id_ciudad, n_nombre_ciudad, k_id_pais) VALUES (?, ?, ?)",
                ciudad, "Ciudad " + n, pais);

        UUID sede = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero,
                                  k_id_cliente, k_id_ciudad)
                VALUES (?, ?, '10', '20', '30-40', ?, ?)
                """,
                sede, "Sede " + unico(), cliente, ciudad);

        UUID area = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede) VALUES (?, ?, ?)",
                area, "Area " + unico(), sede);

        // Un tipo de equipo SIN verificaciones: asi el cierre no exige tabla de lecturas completa, que
        // es otra regla y tiene sus propias pruebas.
        UUID tipo = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,
                                         t_recomendaciones_cuidado, t_tecnologia_predominante)
                VALUES (?, ?, 'Definicion', 'Cuidados', 'Electronica')
                """,
                tipo, "Tipo " + unico());

        UUID marca = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO marca (k_id_marca, n_nombre_marca) VALUES (?, ?)", marca, "Marca " + unico());

        UUID equipoCatalogo = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO equipo (k_id_equipo, k_id_tipo_equipo, k_id_marca) VALUES (?, ?, ?)",
                equipoCatalogo, tipo, marca);

        UUID fabricante = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO fabricante (k_id_fabricante, n_nombre_fabricante) VALUES (?, ?)",
                fabricante, "Fabricante " + unico());

        UUID modelo = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO modelo (k_id_modelo, n_nombre_modelo, k_id_fabricante, k_id_equipo)"
                        + " VALUES (?, ?, ?, ?)",
                modelo, "Modelo " + unico(), fabricante, equipoCatalogo);

        UUID unidad = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo, k_id_area_servicio)
                VALUES (?, ?, ?, ?)
                """,
                unidad, "Serie-" + unico(), modelo, area);

        UUID orden = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO orden_trabajo (k_id_orden_trabajo, k_id_sede,
                                           f_fecha_mantenimiento, n_periodicidad, t_tipo_servicio,
                                           t_estado_ejecucion)
                VALUES (?, ?, ?, ?, ?, 'EN_EJECUCION')
                """,
                // Un correctivo no tiene periodicidad (V69).
                orden, sede, LocalDate.now(), "CORRECTIVO".equals(tipoServicio) ? null : "MENSUAL", tipoServicio);


        UUID reporte = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo, k_id_equipo_cliente)
                VALUES (?, ?, ?)
                """,
                reporte, orden, unidad);

        return new Contexto(cliente, sede, area, unidad, reporte);
    }

    private record Contexto(UUID cliente, UUID sede, UUID area, UUID equipo, UUID reporte) {
    }

    /**
     * Otra orden para el mismo equipo, y su reporte en borrador.
     *
     * <p>Hace falta una orden nueva y no basta otro reporte: el esquema solo admite <b>un reporte
     * activo por (orden, equipo)</b>, y la primera version de esta prueba choco contra
     * {@code UQ_reporte_servicio_activo}. La restriccion tiene razon y la prueba estaba mal: un
     * segundo mantenimiento del mismo equipo es una segunda orden de trabajo.
     */
    private UUID otroReporteEnOtraOrden(Contexto contexto) {
        UUID orden = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO orden_trabajo (k_id_orden_trabajo, k_id_sede,
                                           f_fecha_mantenimiento, n_periodicidad, t_tipo_servicio,
                                           t_estado_ejecucion)
                VALUES (?, ?, ?, 'MENSUAL', 'CALIBRACION', 'EN_EJECUCION')
                """,
                orden, contexto.sede(), LocalDate.now());

        UUID reporte = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo, k_id_equipo_cliente)
                VALUES (?, ?, ?)
                """,
                reporte, orden, contexto.equipo());

        return reporte;
    }

    private void llenarYCerrar(UUID reporte, ServiceResult resultado) {
        serviceReportServicePort.fill(new FillServiceReportCommand(
                reporte, "No enciende", "Fuente danada", "Se cambio la fuente", null, resultado));
        serviceReportServicePort.recordIntake(new RecordIntakeCommand(
                reporte, IntakeState.CONFORME, null, IntakeState.CONFORME, null, List.of()));
        serviceReportServicePort.finish(new FinishServiceReportCommand(reporte));
    }

    @Test
    @DisplayName("cerrar un reporte deja la intervencion en la hoja de vida, sin que nadie la pida")
    void cerrarUnReporteAnotaLaIntervencion() {
        Contexto contexto = unBorrador("CORRECTIVO");

        llenarYCerrar(contexto.reporte(), ServiceResult.OPERATIVO);

        List<Intervention> historial =
                interventionServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted());

        assertThat(historial).hasSize(1);
        assertThat(historial.getFirst().idReporteServicio()).isEqualTo(contexto.reporte());
        assertThat(historial.getFirst().tipoServicio()).isEqualTo(InterventionType.CORRECTIVO);
        assertThat(historial.getFirst().resultado()).isEqualTo(InterventionResult.OPERATIVO);
        assertThat(historial.getFirst().fechaServicio()).isNotNull();
        // Desde V17, tambien que se hizo: los procedimientos, y no la falla ni el diagnostico; desde el
        // 2026-12-03, detras del tipo de servicio. La orden de este contexto no tiene ingeniero, de modo que el
        // responsable queda vacio.
        assertThat(historial.getFirst().descripcion()).isEqualTo("Mantenimiento correctivo · Se cambio la fuente");
        assertThat(historial.getFirst().responsable()).isNull();
    }

    @Test
    @DisplayName("cerrar congela el informe con lo que la hoja de vida decía ese día, y cambiarla después no lo toca")
    void cerrarCongelaElInforme() {
        // Por el servicio real y contra PostgreSQL: el compositor camina la orden, la hoja de vida, el tipo y
        // la empresa de verdad (2026-10-17).
        Contexto contexto = unBorrador("CORRECTIVO");
        String serieDelDia = lifeSheetServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted())
                .identificacion().serie();

        llenarYCerrar(contexto.reporte(), ServiceResult.OPERATIVO);
        jdbcTemplate.update("UPDATE equipo_cliente SET k_serie = 'OTRA-SERIE' WHERE k_id_equipo_cliente = ?",
                contexto.equipo());

        ReportDocumentView informe = serviceReportServicePort.document(contexto.reporte(), ReadScope.unrestricted());
        assertThat(informe.congelado()).isTrue();
        assertThat(informe.documento().equipo().serie()).isEqualTo(serieDelDia);
        assertThat(informe.documento().orden().tipoServicio()).isEqualTo("CORRECTIVO");
        assertThat(informe.documento().cliente().area()).isNotBlank();
    }

    @Test
    @DisplayName("un reporte en borrador no deja nada en la hoja de vida")
    void unBorradorNoAnotaNada() {
        // Una intervencion es un mantenimiento HECHO. Llenar el reporte no es haberlo hecho.
        Contexto contexto = unBorrador("PREVENTIVO");

        serviceReportServicePort.fill(new FillServiceReportCommand(
                contexto.reporte(), "No enciende", "Fuente danada", "Se cambio la fuente",
                null, ServiceResult.OPERATIVO));

        assertThat(interventionServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted()))
                .isEmpty();
    }

    @Test
    @DisplayName("el historial de un equipo recien dado de alta esta vacio, no falta")
    void elHistorialNaceVacio() {
        // Es la aclaracion que ordeno todo este trabajo: la hoja de vida existe desde que el equipo
        // se registra, con su historial en cero. No es que no haya hoja de vida: es que no hay
        // mantenimientos todavia.
        Contexto contexto = unBorrador("PREVENTIVO");

        assertThat(interventionServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted()))
                .isEmpty();
    }

    @Test
    @DisplayName("dos cierres del mismo equipo dejan dos lineas, de la mas reciente a la mas antigua")
    void dosCierresDejanDosLineasOrdenadas() {
        Contexto primero = unBorrador("PREVENTIVO");
        llenarYCerrar(primero.reporte(), ServiceResult.OPERATIVO);

        UUID segundoReporte = otroReporteEnOtraOrden(primero);
        llenarYCerrar(segundoReporte, ServiceResult.FUERA_DE_SERVICIO);

        List<Intervention> historial =
                interventionServicePort.findByEquipment(primero.equipo(), ReadScope.unrestricted());

        assertThat(historial).hasSize(2);
        // El orden es parte del contrato: RF-27 pide el historial ordenado cronologicamente.
        assertThat(historial.getFirst().fechaServicio())
                .isAfterOrEqualTo(historial.getLast().fechaServicio());
        assertThat(historial.getFirst().idReporteServicio()).isEqualTo(segundoReporte);
    }

    // ------------------------------------------------------------------------
    // La hoja de vida: el documento compilado, con el historial dentro
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("la hoja de vida de un equipo recien dado de alta esta completa, con historial en cero")
    void laHojaDeVidaNaceCompleta() {
        // Es la aclaracion que ordeno este trabajo, y por eso es la prueba que la fija: la hoja de
        // vida NO sale de los mantenimientos. Existe desde que el equipo se registra, con sus tres
        // primeras secciones llenas, y el historial empieza vacio.
        Contexto contexto = unBorrador("PREVENTIVO");

        LifeSheet hoja = lifeSheetServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted());

        assertThat(hoja.identificacion().serie()).isNotBlank();
        // El numero de la hoja: lo puso el trigger al insertar el equipo, aunque entrara por SQL, y desde V68
        // termina en el UID del equipo.
        assertThat(hoja.identificacion().numeroHojaVida()).matches(
                "HV-[A-Z][A-Z0-9]{2,5}-" + contexto.equipo().toString().substring(0, 6).toUpperCase());
        assertThat(hoja.identificacion().cliente()).isEqualTo("Hospital Central");
        assertThat(hoja.identificacion().sede()).isNotBlank();
        assertThat(hoja.identificacion().direccionSede()).isEqualTo("Calle 10 # 20 - 30-40");
        assertThat(hoja.identificacion().ciudadSede()).isNotBlank();
        assertThat(hoja.identificacion().areaServicio()).isNotBlank();

        assertThat(hoja.tecnica().tipoEquipo()).isNotBlank();
        assertThat(hoja.tecnica().definicionTecnica()).isEqualTo("Definicion");
        assertThat(hoja.tecnica().tecnologiaPredominante()).isEqualTo("Electronica");
        assertThat(hoja.tecnica().marca()).isNotBlank();
        assertThat(hoja.tecnica().modelo()).isNotBlank();

        assertThat(hoja.fabricante().nombre()).isNotBlank();

        assertThat(hoja.servicioTecnico()).isEmpty();
    }

    @Test
    @DisplayName("la hoja de vida trae el protocolo preventivo del tipo, en su prioridad y con su indicacion")
    void elProtocoloPreventivo() {
        // La seccion «Protocolo preventivo» del formato impreso esperaba a RF-14. Se insertan fuera de
        // orden a proposito: si la hoja ordenara por llegada y no por prioridad, esta prueba lo veria.
        Contexto contexto = unBorrador("PREVENTIVO");
        UUID limpieza = UUID.randomUUID();
        UUID electrico = UUID.randomUUID();
        UUID retirado = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO protocolo (k_id_protocolo, n_nombre, n_clave, t_descripcion, b_estado_activo) VALUES
                    (?, 'HV prueba limpieza', 'hv prueba limpieza', 'Pano y desinfectante.', true),
                    (?, 'HV prueba electrico', 'hv prueba electrico', 'Multimetro.', true),
                    (?, 'HV prueba retirado', 'hv prueba retirado', 'Ya no se hace.', true)
                """,
                limpieza, electrico, retirado);
        String tipo =
                """
                (SELECT m.k_id_tipo_equipo FROM equipo_cliente u
                 JOIN modelo mo ON mo.k_id_modelo = u.k_id_modelo
                 JOIN equipo m ON m.k_id_equipo = mo.k_id_equipo
                 WHERE u.k_id_equipo_cliente = ?)
                """;
        jdbcTemplate.update(
                "INSERT INTO protocolo_tipo_equipo (k_id_tipo_equipo, k_id_protocolo, i_prioridad, t_indicacion, b_estado_activo)"
                        + " SELECT " + tipo + ", ?, 2, NULL, true",
                contexto.equipo(), electrico);
        jdbcTemplate.update(
                "INSERT INTO protocolo_tipo_equipo (k_id_tipo_equipo, k_id_protocolo, i_prioridad, t_indicacion, b_estado_activo)"
                        + " SELECT " + tipo + ", ?, 1, 'Alcohol isopropilico', true",
                contexto.equipo(), limpieza);
        // Una asignacion retirada no es parte del protocolo de hoy.
        jdbcTemplate.update(
                "INSERT INTO protocolo_tipo_equipo (k_id_tipo_equipo, k_id_protocolo, i_prioridad, t_indicacion, b_estado_activo)"
                        + " SELECT " + tipo + ", ?, 1, NULL, false",
                contexto.equipo(), retirado);

        LifeSheet hoja = lifeSheetServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted());

        assertThat(hoja.tecnica().protocoloPreventivo())
                .containsExactly(
                        new LifeSheet.PasoDelProtocolo(
                                1, "HV prueba limpieza", "Pano y desinfectante.", "Alcohol isopropilico"),
                        new LifeSheet.PasoDelProtocolo(2, "HV prueba electrico", "Multimetro.", null));
    }

    @Test
    @DisplayName("un tipo sin protocolos deja la seccion vacia, no nula")
    void sinProtocolo() {
        Contexto contexto = unBorrador("PREVENTIVO");

        LifeSheet hoja = lifeSheetServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted());

        assertThat(hoja.tecnica().protocoloPreventivo()).isNotNull().isEmpty();
    }

    @Test
    @DisplayName("la hoja de vida trae la ficha del modelo, el uso del tipo y el codigo y proveedor de la unidad")
    void laFichaDelModelo() {
        // Desde V15 voltaje y amperaje salen del modelo y no del tipo. Esta prueba existe porque una
        // mutacion que devolvia la ficha vacia sobrevivio: nada miraba de donde salia.
        Contexto contexto = unBorrador("PREVENTIVO");
        jdbcTemplate.update(
                """
                UPDATE modelo SET n_clase_riesgo = 'IIA', d_voltaje = 110, d_amperaje = 2.5
                WHERE k_id_modelo = (SELECT k_id_modelo FROM equipo_cliente WHERE k_id_equipo_cliente = ?)
                """,
                contexto.equipo());
        jdbcTemplate.update(
                """
                UPDATE tipo_equipo SET t_uso = 'Pesaje de pacientes'
                WHERE k_id_tipo_equipo = (
                    SELECT e.k_id_tipo_equipo FROM equipo_cliente u
                    JOIN modelo m ON m.k_id_modelo = u.k_id_modelo
                    JOIN equipo e ON e.k_id_equipo = m.k_id_equipo
                    WHERE u.k_id_equipo_cliente = ?)
                """,
                contexto.equipo());

        jdbcTemplate.update(
                """
                UPDATE equipo_cliente SET n_proveedor = 'Distribuidora Medica'
                WHERE k_id_equipo_cliente = ?
                """,
                contexto.equipo());

        LifeSheet hoja = lifeSheetServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted());

        // El código interno es el identificador corto del equipo (V64), no un dato que se escriba.
        assertThat(hoja.identificacion().codigoInterno())
                .isEqualTo(contexto.equipo().toString().substring(0, 6).toUpperCase(java.util.Locale.ROOT));
        assertThat(hoja.identificacion().proveedor()).isEqualTo("Distribuidora Medica");
        assertThat(hoja.tecnica().fichaTecnica().riesgo()).isEqualTo(RiskClass.IIA);
        assertThat(hoja.tecnica().fichaTecnica().voltaje()).isEqualByComparingTo("110");
        assertThat(hoja.tecnica().fichaTecnica().amperaje()).isEqualByComparingTo("2.50");
        assertThat(hoja.tecnica().uso()).isEqualTo("Pesaje de pacientes");
    }

    @Test
    @DisplayName("la hoja de vida trae a los supervisores vigentes del cliente y sus contactos vigentes")
    void elResponsableYLosContactos() {
        // De extremo a extremo y no con dobles: cruza tres modulos —equipment pide, client decide quien
        // responde, person pone el nombre— y lo que hay que ver es que el cableado llega.
        Contexto contexto = unBorrador("PREVENTIVO");
        UUID persona = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO persona (k_identificador, k_cedula, n_primer_nombre, n_primer_apellido,
                                     t_tipo_persona)
                VALUES (?, ?, 'Carla', 'Ruiz', 'SUPERVISOR')
                """,
                persona, unico());
        jdbcTemplate.update(
                "INSERT INTO supervisor_cliente (k_identificador, k_id_cliente) VALUES (?, ?)",
                persona, contexto.cliente());
        // Uno relevado no responde por el equipo, aunque su fila siga como historial.
        UUID relevado = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO persona (k_identificador, k_cedula, n_primer_nombre, n_primer_apellido,
                                     t_tipo_persona)
                VALUES (?, ?, 'Ana', 'Mora', 'SUPERVISOR')
                """,
                relevado, unico());
        jdbcTemplate.update(
                "INSERT INTO supervisor_cliente (k_identificador, k_id_cliente, b_estado_activo) VALUES (?, ?, false)",
                relevado, contexto.cliente());
        jdbcTemplate.update(
                "INSERT INTO telefono_cliente (k_id_telefono_cliente, n_telefono_cliente, k_id_cliente, i_orden) VALUES (?, '3001112233', ?, 1)",
                UUID.randomUUID(), contexto.cliente());
        jdbcTemplate.update(
                """
                INSERT INTO telefono_cliente (k_id_telefono_cliente, n_telefono_cliente, k_id_cliente,
                                              b_estado_activo, i_orden)
                VALUES (?, '6010000000', ?, false, 2)
                """,
                UUID.randomUUID(), contexto.cliente());
        jdbcTemplate.update(
                "INSERT INTO correo_cliente (k_id_correo_cliente, n_correo_cliente, k_id_cliente, i_orden) VALUES (?, 'compras@hospital.co', ?, 1)",
                UUID.randomUUID(), contexto.cliente());

        LifeSheet hoja = lifeSheetServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted());

        assertThat(hoja.identificacion().responsables()).containsExactly("Carla Ruiz");
        // El telefono retirado no sale: un numero que ya no contesta, impreso en la hoja, es peor que
        // ninguno.
        assertThat(hoja.identificacion().telefonosCliente()).containsExactly("3001112233");
        assertThat(hoja.identificacion().correosCliente()).containsExactly("compras@hospital.co");
    }

    @Test
    @DisplayName("la hoja de vida y el informe que se congela al cerrar llevan los dos primeros correos vigentes (V72)")
    void dosCorreosEnLaHojaYEnElInforme() {
        Contexto contexto = unBorrador("CORRECTIVO");
        // Escritos fuera de orden a proposito: manda la posicion, no la fila. El primero esta retirado, asi
        // que sube el siguiente; el cuarto no cabe.
        String[][] correos = {
            {"cuarto@hospital.co", "4", "true"},
            {"retirado@hospital.co", "1", "false"},
            {"tercero@hospital.co", "3", "true"},
            {"segundo@hospital.co", "2", "true"}
        };
        for (String[] correo : correos) {
            jdbcTemplate.update(
                    """
                    INSERT INTO correo_cliente (k_id_correo_cliente, n_correo_cliente, k_id_cliente, i_orden,
                                                b_estado_activo)
                    VALUES (?, ?, ?, ?, ?)
                    """,
                    UUID.randomUUID(), correo[0], contexto.cliente(), Integer.parseInt(correo[1]),
                    Boolean.parseBoolean(correo[2]));
        }

        LifeSheet hoja = lifeSheetServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted());
        llenarYCerrar(contexto.reporte(), ServiceResult.OPERATIVO);

        assertThat(hoja.identificacion().correosCliente())
                .containsExactly("segundo@hospital.co", "tercero@hospital.co");
        // Lo que el informe congela al cerrar sale del mismo camino: desde hoy solo los dos que se imprimen.
        assertThat(jdbcTemplate.queryForList(
                        """
                        SELECT x.correo FROM reporte_servicio r,
                               jsonb_array_elements_text(r.t_documento -> 'cliente' -> 'correos')
                                   WITH ORDINALITY AS x(correo, i)
                         WHERE r.k_id_reporte_servicio = ? ORDER BY x.i
                        """,
                        String.class, contexto.reporte()))
                .containsExactly("segundo@hospital.co", "tercero@hospital.co");
    }

    private void unTelefono(UUID cliente, String telefono, int orden, boolean activo) {
        jdbcTemplate.update(
                """
                INSERT INTO telefono_cliente (k_id_telefono_cliente, n_telefono_cliente, k_id_cliente, i_orden,
                                              b_estado_activo)
                VALUES (?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), telefono, cliente, orden, activo);
    }

    @Test
    @DisplayName("la hoja de vida lleva los dos primeros telefonos vigentes, y si alguien escoge, los escogidos (V76)")
    void telefonosEnLaHoja() {
        Contexto contexto = unBorrador("PREVENTIVO");
        // Escritos fuera de orden a proposito: manda la posicion. El primero esta retirado y el cuarto no cabe.
        unTelefono(contexto.cliente(), "6014444444", 4, true);
        unTelefono(contexto.cliente(), "6011111111", 1, false);
        unTelefono(contexto.cliente(), "6013333333", 3, true);
        unTelefono(contexto.cliente(), "6012222222", 2, true);

        assertThat(lifeSheetServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted())
                        .identificacion().telefonosCliente())
                .containsExactly("6012222222", "6013333333");

        jdbcTemplate.update("UPDATE telefono_cliente SET b_en_documentos = true WHERE k_id_cliente = ?"
                + " AND n_telefono_cliente = '6014444444'", contexto.cliente());

        assertThat(lifeSheetServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted())
                        .identificacion().telefonosCliente())
                .containsExactly("6014444444");
    }

    @Test
    @DisplayName("un informe cerrado se pinta con los contactos escogidos hoy, y su documento guardado no cambia (V76)")
    void cerradoConLosContactosDeHoy() {
        Contexto contexto = unBorrador("CORRECTIVO");
        unTelefono(contexto.cliente(), "6011111111", 1, true);
        unTelefono(contexto.cliente(), "6012222222", 2, true);
        unTelefono(contexto.cliente(), "6013333333", 3, true);
        jdbcTemplate.update(
                "INSERT INTO correo_cliente (k_id_correo_cliente, n_correo_cliente, k_id_cliente, i_orden)"
                        + " VALUES (?, 'antes@ejemplo.test', ?, 1)",
                UUID.randomUUID(), contexto.cliente());
        llenarYCerrar(contexto.reporte(), ServiceResult.OPERATIVO);
        String congelado = jdbcTemplate.queryForObject(
                "SELECT t_documento::text FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                String.class, contexto.reporte());

        // Despues del cierre el cliente escoge el tercer telefono y cambia de correo.
        jdbcTemplate.update("UPDATE telefono_cliente SET b_en_documentos = true WHERE k_id_cliente = ?"
                + " AND n_telefono_cliente = '6013333333'", contexto.cliente());
        jdbcTemplate.update("UPDATE correo_cliente SET b_estado_activo = false WHERE k_id_cliente = ?",
                contexto.cliente());
        jdbcTemplate.update(
                "INSERT INTO correo_cliente (k_id_correo_cliente, n_correo_cliente, k_id_cliente, i_orden)"
                        + " VALUES (?, 'hoy@ejemplo.test', ?, 2)",
                UUID.randomUUID(), contexto.cliente());

        ReportDocumentView vista = serviceReportServicePort.document(contexto.reporte(), ReadScope.unrestricted());

        assertThat(vista.documento().cliente().telefonos()).containsExactly("6013333333");
        assertThat(vista.documento().cliente().correosVisibles()).containsExactly("hoy@ejemplo.test");
        // Lo demas del bloque sigue siendo lo congelado.
        assertThat(vista.documento().cliente().nombre()).isNotBlank();
        // Y el documento guardado es el mismo, byte a byte: leerlo no lo reescribe.
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT t_documento::text FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                        String.class, contexto.reporte()))
                .isEqualTo(congelado)
                .contains("6011111111", "6012222222", "antes@ejemplo.test")
                .doesNotContain("6013333333", "hoy@ejemplo.test");
    }

    @Test
    @DisplayName("al cerrar un reporte, la cuarta seccion de la hoja de vida deja de estar vacia")
    void laCuartaSeccionSeLlenaAlCerrar() {
        Contexto contexto = unBorrador("CALIBRACION");

        llenarYCerrar(contexto.reporte(), ServiceResult.OPERATIVO);

        LifeSheet hoja = lifeSheetServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted());

        assertThat(hoja.servicioTecnico()).hasSize(1);
        assertThat(hoja.servicioTecnico().getFirst().tipoServicio()).isEqualTo(InterventionType.CALIBRACION);
        // Y las otras tres secciones siguen ahi: cerrar un reporte no cambia que es el equipo.
        assertThat(hoja.tecnica().tipoEquipo()).isNotBlank();
    }

    @Test
    @DisplayName("la hoja de vida de un equipo ajeno no existe para quien pregunta")
    void laHojaDeVidaDeUnEquipoAjeno() {
        Contexto contexto = unBorrador("PREVENTIVO");
        ReadScope deOtroCliente = ReadScope.ofClients(java.util.Set.of(UUID.randomUUID()));

        assertThatThrownBy(() -> lifeSheetServicePort.findByEquipment(contexto.equipo(), deOtroCliente))
                .isInstanceOf(ClientEquipmentNotFoundException.class);
    }

    // ------------------------------------------------------------------------
    // Corregir un reporte: el sustituto reemplaza al anterior
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("corregir un reporte deja UNA linea en la hoja de vida, la del sustituto, y el sustituido no se borra")
    void corregirUnReporteNoDuplicaElMantenimiento() {
        // El flujo que la pantalla de un reporte cerrado indica: «Sustituir», que lo retira y abre el
        // borrador del mismo equipo en un paso (V50). Antes de V14 dejaba dos lineas para un solo
        // mantenimiento.
        Contexto contexto = unBorrador("PREVENTIVO");
        llenarYCerrar(contexto.reporte(), ServiceResult.FUERA_DE_SERVICIO);

        UUID sustituto = serviceReportServicePort.replace(new ReplaceServiceReportCommand(contexto.reporte())).getId();
        llenarYCerrar(sustituto, ServiceResult.OPERATIVO);

        List<Intervention> historial =
                interventionServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted());
        assertThat(historial).hasSize(1);
        assertThat(historial.getFirst().idReporteServicio()).isEqualTo(sustituto);
        assertThat(historial.getFirst().resultado()).isEqualTo(InterventionResult.OPERATIVO);

        // El sustituido no se borra: es el rastro de que hubo una correccion. Hasta V52 lo era su linea, que
        // quedaba apuntando a la nueva; desde entonces la linea se deriva, y el rastro es el propio reporte.
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT t_estado_reporte || ' ' || b_estado_activo FROM reporte_servicio"
                                + " WHERE k_id_reporte_servicio = ?",
                        String.class, contexto.reporte()))
                .isEqualTo("FINALIZADO false");
    }

    @Test
    @DisplayName("sustituir un reporte cerrado SIN cerrar el sustituto deja su linea en la hoja de vida")
    void sustituirSinCerrarNoBorraElMantenimiento() {
        // La otra mitad de la decision: un mantenimiento hecho no desaparece porque su reporte se
        // retire. Solo deja de contar cuando otro cierre lo sustituye. Desde V50 un cerrado no se retira
        // solo, sino al sustituirlo, y mientras el sustituto sea un borrador la linea es la del retirado.
        Contexto contexto = unBorrador("CORRECTIVO");
        llenarYCerrar(contexto.reporte(), ServiceResult.OPERATIVO);

        serviceReportServicePort.replace(new ReplaceServiceReportCommand(contexto.reporte()));

        assertThat(interventionServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted()))
                .singleElement().extracting(Intervention::idReporteServicio).isEqualTo(contexto.reporte());
    }

    @Test
    @DisplayName("un mantenimiento en OTRA orden del mismo equipo no reemplaza a nadie")
    void otraOrdenNoEsUnaCorreccion() {
        Contexto contexto = unBorrador("PREVENTIVO");
        llenarYCerrar(contexto.reporte(), ServiceResult.OPERATIVO);

        llenarYCerrar(otroReporteEnOtraOrden(contexto), ServiceResult.OPERATIVO);

        assertThat(interventionServicePort.findByEquipment(contexto.equipo(), ReadScope.unrestricted()))
                .hasSize(2);
    }
}

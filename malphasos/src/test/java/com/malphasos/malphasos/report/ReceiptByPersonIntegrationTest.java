package com.malphasos.malphasos.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.report.application.model.ReportDocumentView;
import com.malphasos.malphasos.report.application.ports.input.ServiceReportServicePort;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.FillServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.FinishServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.ReceiptScope;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordIntakeCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.ReplaceServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.SignReceiptCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.ReportSheetComposer;
import com.malphasos.malphasos.report.domain.exception.ReceiverNotSupervisorException;
import com.malphasos.malphasos.report.domain.serviceReport.Handover;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.infrastructure.output.pdf.PrintableReportRenderer;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.shared.domain.image.DocumentImage;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.UUID;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Quien recibe como persona registrada (V55, 2026-11-01), de extremo a extremo: el supervisor del cliente
 * que recibe y aprueba a la vez, como el doctor de un consultorio. Cruza el reporte, la orden, el cliente
 * que dice quién supervisa y la persona con su nombre, y lo que hay que ver es que el nombre no se copia y
 * aun así llega al documento.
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
            "DELETE FROM protocolo_tipo_equipo",
            "DELETE FROM tipo_equipo",
            "DELETE FROM area_servicio",
            "DELETE FROM sede",
            "DELETE FROM supervisor_cliente",
            "DELETE FROM cliente",
            "DELETE FROM persona WHERE n_primer_apellido = 'Recibido'"
        },
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ReceiptByPersonIntegrationTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 4, 5, 6};

    @Autowired private ServiceReportServicePort reportes;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private PrintableReportRenderer renderer;

    private String unico() {
        return String.format("%010d", Math.floorMod(System.nanoTime(), 10_000_000_000L));
    }

    private record Escenario(UUID cliente, UUID uno, UUID dos, UUID supervisor) {
    }

    private UUID unaPersona(String tipo, String nombre) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO persona (k_identificador, k_cedula, n_primer_nombre, n_primer_apellido, t_tipo_persona)
                VALUES (?, ?, ?, 'Recibido', ?)
                """,
                id, unico(), nombre, tipo);
        return id;
    }

    /**
     * Un cliente con su supervisora y una orden en ejecución con dos reportes cerrados por el servicio, que
     * congela su documento (V51): desde el 2026-12-15 solo se firma el recibido de un reporte cerrado.
     */
    private Escenario unaOrdenConDosReportes() {
        return unaOrdenConDosReportes(true);
    }

    /** Con {@code cerrarElSegundo} falso, el segundo se queda en borrador. */
    private Escenario unaOrdenConDosReportes(boolean cerrarElSegundo) {
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO cliente (k_id_cliente, k_documento, n_tipo_identificacion, n_razon_social) VALUES (?, ?, 'NIT_juridico', ?)",
                cliente, unico(), "Consultorio " + unico());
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
        UUID area = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede) VALUES (?, ?, ?)",
                area, "Area " + unico(), sede);
        UUID tipo = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo, t_definicion_tecnica,
                                         t_recomendaciones_cuidado, t_tecnologia_predominante)
                VALUES (?, ?, 'Definicion', 'Cuidados', 'Electronica')
                """,
                tipo, "Tipo " + unico());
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

        UUID orden = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO orden_trabajo (k_id_orden_trabajo, k_id_sede, f_fecha_mantenimiento,
                                           n_periodicidad, t_tipo_servicio, t_estado_ejecucion)
                VALUES (?, ?, ?, NULL, 'CORRECTIVO', 'EN_EJECUCION')
                """,
                orden, sede, LocalDate.now());
        UUID[] ids = new UUID[2];
        for (int i = 0; i < 2; i++) {
            UUID unidad = UUID.randomUUID();
            jdbcTemplate.update(
                    "INSERT INTO equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo, k_id_area_servicio) VALUES (?, ?, ?, ?)",
                    unidad, "Serie-" + unico(), modelo, area);
            ids[i] = UUID.randomUUID();
            jdbcTemplate.update(
                    """
                    INSERT INTO reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo, k_id_equipo_cliente,
                                                  t_estado_reporte)
                    VALUES (?, ?, ?, 'BORRADOR')
                    """,
                    ids[i], orden, unidad);
        }

        UUID supervisor = unaPersona("SUPERVISOR", "Dora");
        jdbcTemplate.update(
                "INSERT INTO supervisor_cliente (k_identificador, k_id_cliente, n_cargo) VALUES (?, ?, 'Médica propietaria')",
                supervisor, cliente);

        cerrar(ids[0]);
        if (cerrarElSegundo) {
            cerrar(ids[1]);
        }

        return new Escenario(cliente, ids[0], ids[1], supervisor);
    }

    private void cerrar(UUID reporte) {
        reportes.recordIntake(new RecordIntakeCommand(
                reporte, IntakeState.CONFORME, null, IntakeState.CONFORME, null, List.of()));
        reportes.fill(new FillServiceReportCommand(
                reporte, null, null, "Limpieza", null, null, null, ServiceResult.OPERATIVO));
        reportes.finish(new FinishServiceReportCommand(reporte));
    }

    private SignReceiptCommand porPersona(UUID reporte, UUID persona, ReceiptScope alcance) {
        return new SignReceiptCommand(reporte, null, null, null, PNG, alcance, persona);
    }

    private SignReceiptCommand porPersona(UUID reporte, UUID persona, ReceiptScope alcance, List<UUID> lista) {
        return new SignReceiptCommand(reporte, null, null, null, PNG, alcance, persona, lista);
    }

    private static byte[] unPng(int marca) {
        return new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', (byte) marca, 7, 7};
    }

    /** Espera a que la otra petición termine, devolviendo lo que lanzó o nulo. */
    private static Throwable loQueLanzo(CompletableFuture<?> peticion) throws Exception {
        try {
            peticion.get(30, TimeUnit.SECONDS);
            return null;
        } catch (ExecutionException fallo) {
            return fallo.getCause();
        }
    }

    @Test
    @DisplayName("la supervisora firma el recibido de toda la orden: su ficha y no su nombre copiado")
    void firmaLaSupervisora() {
        Escenario e = unaOrdenConDosReportes();

        reportes.signReceipt(porPersona(e.uno(), e.supervisor(), ReceiptScope.ORDEN, List.of(e.uno(), e.dos())));

        for (UUID reporte : new UUID[] {e.uno(), e.dos()}) {
            assertThat(jdbcTemplate.queryForMap(
                            "SELECT k_id_recibe, t_contenido ->> 'recibe' AS recibe, k_huella_firma_recibe"
                                    + " FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            reporte))
                    .containsEntry("k_id_recibe", e.supervisor())
                    .containsEntry("recibe", null)
                    .doesNotContainEntry("k_huella_firma_recibe", null);
        }
    }

    @Test
    @DisplayName("el documento la nombra por su ficha, con el cargo con que supervisa al cliente")
    void elDocumentoLaNombra() {
        Escenario e = unaOrdenConDosReportes();
        reportes.signReceipt(porPersona(e.uno(), e.supervisor(), ReceiptScope.REPORTE));

        ReportDocumentView vista = reportes.document(e.uno(), ReadScope.unrestricted());

        assertThat(vista.recibe()).isEqualTo(new Handover("Dora Recibido",
                jdbcTemplate.queryForObject("SELECT k_cedula FROM persona WHERE k_identificador = ?", String.class,
                        e.supervisor()),
                "Médica propietaria"));
        assertThat(vista.firmaRecibe()).isNotNull();
    }

    @Test
    @DisplayName("quien no supervisa a ese cliente no firma como persona registrada: se la escribe por su nombre")
    void soloSuSupervisora() {
        Escenario e = unaOrdenConDosReportes();
        Escenario otro = unaOrdenConDosReportes();
        UUID ingeniero = unaPersona("ENGINEER", "Ivan");

        for (UUID quien : new UUID[] {otro.supervisor(), ingeniero}) {
            assertThatThrownBy(() -> reportes.signReceipt(porPersona(e.uno(), quien, ReceiptScope.REPORTE)))
                    .isInstanceOf(ReceiverNotSupervisorException.class);
        }
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT k_huella_firma_recibe FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                        String.class, e.uno()))
                .isNull();
    }

    @Test
    @DisplayName("una persona registrada o un nombre escrito, no las dos cosas, y el esquema tampoco lo admite")
    void noLasDosCosas() {
        Escenario e = unaOrdenConDosReportes();

        assertThatThrownBy(() -> reportes.signReceipt(new SignReceiptCommand(
                        e.uno(), "Luis", null, null, PNG, ReceiptScope.REPORTE, e.supervisor())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no las dos cosas");
        assertThatThrownBy(() -> jdbcTemplate.update(
                        "UPDATE reporte_servicio SET k_id_recibe = ?, t_contenido = jsonb_set(t_contenido, '{recibe}',"
                                + " '{\"nombre\": \"Luis\", \"cedula\": null, \"cargo\": null}')"
                                + " WHERE k_id_reporte_servicio = ?",
                        e.supervisor(), e.uno()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("por su nombre sigue funcionando como antes de V55")
    void porSuNombre() {
        Escenario e = unaOrdenConDosReportes();

        reportes.signReceipt(new SignReceiptCommand(e.uno(), "Luis Gómez", null, "Jefe de sede", PNG, ReceiptScope.REPORTE));

        assertThat(reportes.document(e.uno(), ReadScope.unrestricted()).recibe())
                .isEqualTo(new Handover("Luis Gómez", null, "Jefe de sede"));
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT k_id_recibe FROM reporte_servicio WHERE k_id_reporte_servicio = ?", UUID.class, e.uno()))
                .isNull();
    }

    @Test
    @DisplayName("la orden con un reporte sin cerrar no se firma: 409, ninguna firma y ninguna imagen guardada")
    void todoONada() {
        Escenario e = unaOrdenConDosReportes(false);
        byte[] firma = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 9, 9, 9};
        String huella = new DocumentImage(firma, "image/png").huella();

        assertThatThrownBy(() -> reportes.signReceipt(new SignReceiptCommand(
                        e.uno(), "Luis Gómez", null, null, firma, ReceiptScope.ORDEN, null, List.of(e.uno()))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Falta 1 reporte por cerrar en la orden");

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM reporte_servicio WHERE k_id_orden_trabajo ="
                                + " (SELECT k_id_orden_trabajo FROM reporte_servicio WHERE k_id_reporte_servicio = ?)"
                                + " AND k_huella_firma_recibe IS NOT NULL",
                        Integer.class, e.uno()))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM imagen_documento WHERE k_huella = ?", Integer.class, huella))
                .isZero();
    }

    @Test
    @DisplayName("un borrador no se firma ni pedido solo: 409 y nada guardado")
    void unBorradorNoSeFirma() {
        Escenario e = unaOrdenConDosReportes(false);

        assertThatThrownBy(() -> reportes.signReceipt(new SignReceiptCommand(
                        e.dos(), "Luis Gómez", null, null, PNG, ReceiptScope.REPORTE)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Solo se firma el recibido de un reporte cerrado");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT k_huella_firma_recibe FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                        String.class, e.dos()))
                .isNull();
    }

    // --- Datos con la forma de los de antes del lote, en PostgreSQL (QA, 2026-12-16) ----------------

    /** El identificador del reporte activo de ese equipo, para seguir a un sustituto. */
    private UUID activoDelEquipoDe(UUID reporte) {
        return jdbcTemplate.queryForObject(
                "SELECT k_id_reporte_servicio FROM reporte_servicio WHERE b_estado_activo AND k_id_equipo_cliente ="
                        + " (SELECT k_id_equipo_cliente FROM reporte_servicio WHERE k_id_reporte_servicio = ?)",
                UUID.class, reporte);
    }

    private String huellaDe(UUID reporte) {
        return jdbcTemplate.queryForObject(
                "SELECT k_huella_firma_recibe FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                String.class, reporte);
    }

    @Test
    @DisplayName("un borrador firmado antes del lote, como lo dejó V39: bloquea la orden hasta cerrarse, y al cerrarse"
            + " sale firmado y no vuelve a la lista")
    void borradorFirmadoDeAntes() {
        Escenario e = unaOrdenConDosReportes(false);
        byte[] vieja = unPng(4);
        String huellaVieja = new DocumentImage(vieja, "image/png").huella();
        jdbcTemplate.update(
                "INSERT INTO imagen_documento (k_huella, b_contenido, t_tipo) VALUES (?, ?, 'image/png')"
                        + " ON CONFLICT (k_huella) DO NOTHING",
                huellaVieja, vieja);
        jdbcTemplate.update(
                "UPDATE reporte_servicio SET k_huella_firma_recibe = ?, f_firma_recibe = ?, t_contenido ="
                        + " jsonb_set(t_contenido, '{recibe}', '{\"nombre\": \"Marta Ruiz\", \"cedula\": null,"
                        + " \"cargo\": \"Jefe de sede\"}') WHERE k_id_reporte_servicio = ?",
                huellaVieja, LocalDateTime.of(2026, 12, 1, 10, 0), e.dos());

        assertThatThrownBy(() -> reportes.signReceipt(new SignReceiptCommand(
                        e.uno(), "Luis Gómez", null, null, PNG, ReceiptScope.ORDEN, null, List.of(e.uno()))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Falta 1 reporte por cerrar en la orden");
        assertThat(huellaDe(e.uno())).isNull();

        cerrar(e.dos());

        assertThat(huellaDe(e.dos())).isEqualTo(huellaVieja);
        // Firmado ya, no es de los que faltan: nombrarlo es una lista que cambió, y sin él la orden se firma.
        assertThatThrownBy(() -> reportes.signReceipt(new SignReceiptCommand(
                        e.uno(), "Luis Gómez", null, null, PNG, ReceiptScope.ORDEN, null, List.of(e.uno(), e.dos()))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("La lista de reportes cambio");
        List<?> firmados = reportes.signReceipt(new SignReceiptCommand(
                e.uno(), "Luis Gómez", null, null, PNG, ReceiptScope.ORDEN, null, List.of(e.uno())));

        assertThat(firmados).hasSize(1);
        assertThat(huellaDe(e.dos())).isEqualTo(huellaVieja);
        ReportDocumentView vista = reportes.document(e.dos(), ReadScope.unrestricted());
        assertThat(vista.recibe()).isEqualTo(new Handover("Marta Ruiz", null, "Jefe de sede"));
        assertThat(vista.firmaRecibe()).isNotNull();
        assertThat(vista.firmaRecibe().huella()).isEqualTo(huellaVieja);
    }

    @Test
    @DisplayName("una orden con un reporte firmado y sustituido: el sustituto vuelve a estar por firmar, y la orden"
            + " espera a que se cierre")
    void elSustitutoVuelveAPedirFirma() {
        Escenario e = unaOrdenConDosReportes();
        reportes.signReceipt(new SignReceiptCommand(e.uno(), "Ana Pérez", null, null, unPng(5), ReceiptScope.ORDEN,
                null, List.of(e.uno(), e.dos())));

        reportes.replace(new ReplaceServiceReportCommand(e.dos()));
        UUID sustituto = activoDelEquipoDe(e.dos());
        assertThat(sustituto).isNotEqualTo(e.dos());
        assertThat(huellaDe(sustituto)).as("la firma era del reporte retirado, no del equipo").isNull();

        assertThatThrownBy(() -> reportes.signReceipt(new SignReceiptCommand(
                        sustituto, "Ana Pérez", null, null, unPng(6), ReceiptScope.ORDEN, null, List.of(sustituto))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Falta 1 reporte por cerrar en la orden");

        cerrar(sustituto);
        assertThatThrownBy(() -> reportes.signReceipt(new SignReceiptCommand(
                        sustituto, "Ana Pérez", null, null, unPng(6), ReceiptScope.ORDEN, null,
                        List.of(sustituto, e.uno()))))
                .as("el firmado de antes no se vuelve a firmar")
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("La lista de reportes cambio");
        reportes.signReceipt(new SignReceiptCommand(
                sustituto, "Ana Pérez", null, null, unPng(6), ReceiptScope.ORDEN, null, List.of(sustituto)));

        assertThat(huellaDe(sustituto)).isEqualTo(new DocumentImage(unPng(6), "image/png").huella());
        assertThat(huellaDe(e.uno())).isEqualTo(new DocumentImage(unPng(5), "image/png").huella());
    }

    /** El HTML del informe de ese reporte tal como se mandaría a Gotenberg: de él sale la huella del PDF guardado. */
    private Document informe(UUID reporte) {
        return Jsoup.parse(renderer.render(
                ReportSheetComposer.compose(reportes.document(reporte, ReadScope.unrestricted())), 0));
    }

    @Test
    @DisplayName("la firma dada después de cerrar sale en el informe impreso: cambia su HTML, y con él el PDF guardado")
    void laFirmaSaleEnElInformeTrasCerrar() {
        Escenario e = unaOrdenConDosReportes();
        assertThat(informe(e.uno()).select("[data-firma-recibe-trazo]")).isEmpty();
        byte[] png = unPng(8);

        reportes.signReceipt(new SignReceiptCommand(
                e.uno(), "Luis Gómez", "79111222", "Jefe de sede", png, ReceiptScope.REPORTE));

        Document firmado = informe(e.uno());
        assertThat(firmado.selectFirst("[data-firma-recibe-trazo]").attr("src"))
                .isEqualTo(new DocumentImage(png, "image/png").dataUri());
        assertThat(firmado.selectFirst("[data-firma-recibe]").text()).isEqualTo("Luis Gómez · C.C. 79111222");
    }

    // --- Dos escrituras a la vez (ronda 1 de revisión, 2026-12-15) --------------------------------
    //
    // La primera se queda abierta dentro de una transacción hasta que la prueba la suelta; la segunda va en otro
    // hilo, con la suya. Sin el bloqueo, la segunda no espera: termina mientras la primera sigue abierta.

    @Test
    @DisplayName("dos firmas a la vez: la segunda espera a la primera, responde 409, y quedan el nombre y la huella de la ganadora")
    void dosFirmasALaVez() throws Exception {
        Escenario e = unaOrdenConDosReportes();
        byte[] deAna = unPng(1);
        byte[] deLuis = unPng(2);
        CountDownLatch firmoAna = new CountDownLatch(1);
        CountDownLatch soltar = new CountDownLatch(1);
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try {
            CompletableFuture<Void> ana = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(t -> {
                reportes.signReceipt(new SignReceiptCommand(e.uno(), "Ana Pérez", null, null, deAna,
                        ReceiptScope.ORDEN, null, List.of(e.uno(), e.dos())));
                firmoAna.countDown();
                esperar(soltar);
            }), hilos);
            assertThat(firmoAna.await(30, TimeUnit.SECONDS)).isTrue();

            CompletableFuture<?> luis = CompletableFuture.runAsync(() -> reportes.signReceipt(new SignReceiptCommand(
                    e.dos(), "Luis Gómez", null, null, deLuis, ReceiptScope.REPORTE)), hilos);
            Thread.sleep(500);
            assertThat(luis).as("la segunda firma espera a que la primera termine").isNotDone();

            soltar.countDown();
            assertThat(loQueLanzo(ana)).isNull();
            assertThat(loQueLanzo(luis))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("ya tiene la firma");
        } finally {
            soltar.countDown();
            hilos.shutdownNow();
        }

        for (UUID reporte : new UUID[] {e.uno(), e.dos()}) {
            assertThat(jdbcTemplate.queryForMap(
                            "SELECT t_contenido -> 'recibe' ->> 'nombre' AS nombre, k_huella_firma_recibe AS huella"
                                    + " FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            reporte))
                    .containsEntry("nombre", "Ana Pérez")
                    .containsEntry("huella", new DocumentImage(deAna, "image/png").huella());
        }
    }

    @Test
    @DisplayName("firmar la orden mientras se sustituye uno: la sustitución espera, y el reporte retirado sigue retirado")
    void firmaContraSustitucion() throws Exception {
        Escenario e = unaOrdenConDosReportes();
        CountDownLatch firmo = new CountDownLatch(1);
        CountDownLatch soltar = new CountDownLatch(1);
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try {
            CompletableFuture<Void> firma = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(t -> {
                reportes.signReceipt(new SignReceiptCommand(e.uno(), "Ana Pérez", null, null, unPng(3),
                        ReceiptScope.ORDEN, null, List.of(e.uno(), e.dos())));
                firmo.countDown();
                esperar(soltar);
            }), hilos);
            assertThat(firmo.await(30, TimeUnit.SECONDS)).isTrue();

            CompletableFuture<?> sustitucion = CompletableFuture.runAsync(
                    () -> reportes.replace(new ReplaceServiceReportCommand(e.dos())), hilos);
            Thread.sleep(500);
            assertThat(sustitucion).as("la sustitución espera a que la firma termine").isNotDone();

            soltar.countDown();
            assertThat(loQueLanzo(firma)).isNull();
            assertThat(loQueLanzo(sustitucion)).isNull();
        } finally {
            soltar.countDown();
            hilos.shutdownNow();
        }

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT b_estado_activo FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                        Boolean.class, e.dos()))
                .isFalse();
        // La sustitución leyó el reporte después de la firma: el retirado conserva lo que la firma le puso. Sin el
        // bloqueo, la sustitución lo leía antes, esperaba solo al guardar, y reescribía la fila sin la firma.
        assertThat(jdbcTemplate.queryForMap(
                        "SELECT t_contenido -> 'recibe' ->> 'nombre' AS nombre, k_huella_firma_recibe AS huella"
                                + " FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                        e.dos()))
                .containsEntry("nombre", "Ana Pérez")
                .containsEntry("huella", new DocumentImage(unPng(3), "image/png").huella());
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM reporte_servicio WHERE k_id_orden_trabajo ="
                                + " (SELECT k_id_orden_trabajo FROM reporte_servicio WHERE k_id_reporte_servicio = ?)"
                                + " AND b_estado_activo AND t_estado_reporte = 'BORRADOR'",
                        Integer.class, e.dos()))
                .isOne();
    }

    private static void esperar(CountDownLatch soltar) {
        try {
            if (!soltar.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("La prueba no solto la transaccion");
            }
        } catch (InterruptedException interrumpido) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrumpido);
        }
    }
}

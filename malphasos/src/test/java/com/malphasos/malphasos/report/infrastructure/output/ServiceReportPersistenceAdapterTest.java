package com.malphasos.malphasos.report.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.equipment.domain.brand.Brand;
import com.malphasos.malphasos.equipment.domain.equipment.Equipment;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationMode;
import com.malphasos.malphasos.equipment.domain.equipmentType.TypeVerification;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationPoint;
import com.malphasos.malphasos.equipment.domain.magnitude.Magnitude;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.manufacturer.Manufacturer;
import com.malphasos.malphasos.equipment.domain.model.Model;
import com.malphasos.malphasos.equipment.infrastructure.output.BrandPersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.EquipmentPersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.EquipmentTypePersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.ManufacturerPersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.MetrologyCatalogPersistenceAdapter;
import com.malphasos.malphasos.equipment.infrastructure.output.ModelPersistenceAdapter;
import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.application.model.WorkOrderReportProgress;
import com.malphasos.malphasos.shared.domain.image.DocumentImage;
import com.malphasos.malphasos.shared.infrastructure.output.image.DocumentImageStoreAdapter;
import com.malphasos.malphasos.report.domain.serviceReport.Handover;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeCheck;
import com.malphasos.malphasos.report.domain.serviceReport.ReceiptSignature;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeState;
import com.malphasos.malphasos.report.domain.serviceReport.ReportAccessory;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.UsedReferenceStandard;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationReading;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationStandard;
import com.malphasos.malphasos.workorder.domain.workOrder.Periodicity;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import com.malphasos.malphasos.workorder.infrastructure.output.WorkOrderPersistenceAdapter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import com.malphasos.malphasos.report.domain.serviceReport.ReportStep;
import com.malphasos.malphasos.report.domain.serviceReport.StepState;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

/**
 * La persistencia de los reportes de servicio contra un PostgreSQL real.
 *
 * <p><b>Por qué existe esta clase, escrita a la vez que el adaptador y no cuatro tandas después.</b>
 * {@code ServiceReportServiceTest} usa un doble del puerto, de modo que sin esto nada ejercería el
 * mapper. Y ahí no vive un mapeo trivial: vive la conciliación de las lecturas, donde una lectura
 * corregida <b>pasa a inactiva sin desaparecer</b> y la nueva se inserta al lado. En
 * {@code work-order} esa ausencia duró cuatro tandas y destapó un adaptador sin
 * {@code @Transactional} que era inservible por su cuenta; aquí se cubre desde el primer día.
 *
 * <p>Las comprobaciones van contra la tabla con SQL directo a propósito. Preguntarle al agregado
 * cuántas lecturas tiene lo contestaría el mapper, que es justo la pieza bajo prueba.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Sql(
        statements = {
            "DELETE FROM protocolo",
            "DELETE FROM reporte_servicio",
            "DELETE FROM imagen_documento",
            "DELETE FROM equipo_patron",
            "DELETE FROM orden_trabajo",
            "DELETE FROM equipo_cliente",
            "DELETE FROM modelo",
            "DELETE FROM equipo",
            "DELETE FROM punto_verificacion",
            "DELETE FROM verificacion_tipo_equipo",
            "DELETE FROM tipo_equipo",
            "DELETE FROM marca",
            "DELETE FROM fabricante",
            "DELETE FROM area_servicio",
            "DELETE FROM sede",
            "DELETE FROM cliente",
            "DELETE FROM ciudad",
            "DELETE FROM pais",
            "DELETE FROM persona"
        },
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ServiceReportPersistenceAdapterTest {

    @Autowired private ServiceReportPersistenceAdapter adapter;
    @Autowired private WorkOrderPersistenceAdapter workOrderAdapter;
    @Autowired private ManufacturerPersistenceAdapter manufacturerAdapter;
    @Autowired private BrandPersistenceAdapter brandAdapter;
    @Autowired private EquipmentTypePersistenceAdapter equipmentTypeAdapter;
    @Autowired private EquipmentPersistenceAdapter equipmentAdapter;
    @Autowired private ModelPersistenceAdapter modelAdapter;
    @Autowired private MetrologyCatalogPersistenceAdapter metrologyAdapter;
    @Autowired private JdbcTemplate jdbcTemplate;

    // ---------------------------------------------------------------------------
    // Andamiaje: un reporte no existe sin un equipo dentro de una orden
    // ---------------------------------------------------------------------------

    private String unico() {
        return String.valueOf(System.nanoTime());
    }

    private UUID unCliente() {
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO cliente (k_id_cliente, k_documento, n_tipo_identificacion, n_razon_social)
                VALUES (?, ?, 'NIT_juridico', 'Hospital')
                """,
                cliente, String.valueOf(System.nanoTime() % 10_000_000_000L));

        return cliente;
    }

    private UUID unaSedeDe(UUID cliente) {
        UUID pais = UUID.randomUUID();
        UUID ciudad = UUID.randomUUID();
        UUID sede = UUID.randomUUID();
        long n = System.nanoTime();
        String iso = CodigoIsoLibre.en(jdbcTemplate);

        jdbcTemplate.update(
                "INSERT INTO pais (k_id_pais, k_codigo_iso, n_nombre_pais) VALUES (?, ?, ?)",
                pais, iso, "Pais " + n);
        jdbcTemplate.update(
                "INSERT INTO ciudad (k_id_ciudad, n_nombre_ciudad, k_id_pais) VALUES (?, ?, ?)",
                ciudad, "Ciudad " + n, pais);
        jdbcTemplate.update(
                """
                INSERT INTO sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero,
                                  k_id_cliente, k_id_ciudad)
                VALUES (?, ?, '10', '20', '30-40', ?, ?)
                """,
                sede, "Sede " + n, cliente, ciudad);

        return sede;
    }

    private UUID unAreaDe(UUID sede) {
        UUID area = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede) VALUES (?, ?, ?)",
                area, "Area " + unico(), sede);

        return area;
    }

    /**
     * Un tipo verificable en un punto, para tener una verificación y un punto reales a los que apuntar.
     *
     * <p>La magnitud y la unidad se <b>leen del catálogo sembrado por {@code V10}</b>: no se pueden
     * inventar, porque el esquema exige que la unidad exista y la magnitud es la de la unidad.
     */
    private EquipmentType unTipoVerificable() {
        Magnitude presion = metrologyAdapter.findAllMagnitudes().stream()
                .filter(m -> m.codigo().equals("presion"))
                .findFirst()
                .orElseThrow();
        MeasurementUnit mmhg = metrologyAdapter.findUnitsByMagnitude(presion.id()).stream()
                .filter(u -> u.simbolo().equals("mmHg"))
                .findFirst()
                .orElseThrow();

        return equipmentTypeAdapter.save(EquipmentType.create(
                "Tipo " + unico(), "Definicion", "Cuidados", "Electronica", null, null,
                List.of(TypeVerification.of(presion, mmhg, VerificationMode.PATRON_CONSTANTE,
                        List.of(VerificationPoint.of(1, new BigDecimal("50")))))));
    }

    private UUID unModeloDe(EquipmentType tipo) {
        Manufacturer fabricante =
                manufacturerAdapter.save(Manufacturer.create("Draeger " + unico(), null));
        Brand marca = brandAdapter.save(Brand.create("Marca " + unico()));
        Equipment asociacion = equipmentAdapter.save(Equipment.create(tipo.getId(), marca.getId()));

        return modelAdapter.save(Model.create("Modelo " + unico(), null, fabricante.getId(), asociacion.getId())).getId();
    }

    private UUID unEquipoEn(UUID area, UUID modelo) {
        UUID unidad = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo, k_id_area_servicio)
                VALUES (?, ?, ?, ?)
                """,
                unidad, "SN-" + unico(), modelo, area);

        return unidad;
    }

    /** Un equipo dentro del alcance de una orden guardada: el único destino que el reporte admite. */
    private Alcance unAlcance() {
        EquipmentType tipo = unTipoVerificable();
        UUID cliente = unCliente();
        UUID sede = unaSedeDe(cliente);
        UUID area = unAreaDe(sede);
        UUID equipo = unEquipoEn(area, unModeloDe(tipo));

        WorkOrder orden = WorkOrder.schedule(
                cliente, sede, LocalDate.of(2026, 10, 1), Periodicity.ANUAL, ServiceType.PREVENTIVO);
        workOrderAdapter.save(orden);

        TypeVerification verificacion = tipo.verificacionesActivas().getFirst();

        return new Alcance(orden.getId(), equipo, verificacion.id(),
                verificacion.puntosActivos().getFirst().id());
    }

    /**
     * Lo que hace falta nombrar para abrir un reporte y ponerle lecturas.
     *
     * <p>Lleva la verificación desde el 2026-10-03: una lectura ya no se identifica solo por su punto,
     * porque con dos magnitudes variables el punto nulo no distingue nada.
     */
    private record Alcance(UUID orden, UUID equipo, UUID verificacion, UUID punto) {
    }

    /**
     * Cuántos elementos tiene un arreglo del documento del reporte (V59): {@code pasos}, {@code accesorios}, o
     * los {@code lecturas} y {@code patrones} de todas sus verificaciones.
     */
    private Integer enElDocumento(UUID reporte, String arreglo) {
        String sql = switch (arreglo) {
            case "lecturas", "patrones" -> "SELECT count(*) FROM reporte_servicio,"
                    + " jsonb_array_elements(t_contenido -> 'verificaciones') v,"
                    + " jsonb_array_elements(v -> '" + arreglo + "') WHERE k_id_reporte_servicio = ?";
            default -> "SELECT jsonb_array_length(t_contenido -> '" + arreglo + "') FROM reporte_servicio"
                    + " WHERE k_id_reporte_servicio = ?";
        };

        return jdbcTemplate.queryForObject(sql, Integer.class, reporte);
    }

    // ---------------------------------------------------------------------------

    @Nested
    @DisplayName("El informe congelado (V37)")
    class ElInformeCongelado {

        @Autowired private DocumentImageStoreAdapter logos;

        private static final UUID VERIFICACION = UUID.randomUUID();
        private static final UUID PUNTO = UUID.randomUUID();

        private ReportDocument completo() {
            return new ReportDocument(ReportDocument.VERSION,
                    new ReportDocument.Orden("4F2A9C", "CORRECTIVO", true, "TRIMESTRAL", LocalDate.of(2026, 10, 1)),
                    new ReportDocument.Cliente("Clínica del Norte", "900.111.222-3", "Sede Norte", "Calle 1",
                            "Ciudad", "Urgencias", List.of("Ana", "Luis"), List.of("601 1"), List.of()),
                    new ReportDocument.Equipo("Báscula", "Kern", "MS-200", "SN-1", "HV-CDN-0001", null, "BAS-3",
                            "Electrónica", "Pesar", "IIA", "AC", new BigDecimal("110"), 20, new BigDecimal("0.50"), 60),
                    List.of(new ReportDocument.Verificacion(VERIFICACION, "Masa", "kg", 3, new BigDecimal("0.0500"),
                            List.of(new ReportDocument.Punto(PUNTO, new BigDecimal("10.5000"))))),
                    new ReportDocument.Empresa("Ejemplo S.A.S.", null, null, null, null, "Garantía", null, "FT-2",
                            "a".repeat(64), null),
                    "Ana Pérez",
                    "b".repeat(64),
                    List.of(new ReportDocument.Paso(UUID.fromString("0e0e0e0e-0000-4000-8000-0000000000aa"), 1,
                            "Limpieza", "Paño.", "Con guantes")),
                    List.of(new ReportDocument.Patron(VERIFICACION, new UsedReferenceStandard(
                            UUID.fromString("0e0e0e0e-0000-4000-8000-0000000000bb"), "Juego de pesas", "Kern", "KF1-1",
                            "CAL-1", LocalDate.of(2027, 4, 30), "MS-F1", "BB-PAT-003", "1 mg a 2 kg", "0,1 mg",
                            LocalDate.of(2026, 4, 30), "Metrologia Andina"))));
        }

        private ServiceReport cerrado(ReportDocument documento) {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.finish(documento, LocalDateTime.now());
            return reporte;
        }

        @Test
        @DisplayName("el documento vuelve igual, con sus decimales, sus fechas y sus listas en orden")
        void idaYVuelta() {
            ServiceReport reporte = cerrado(completo());
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getDocumento()).isEqualTo(completo());
            assertThat(recuperado.isDocumentoTardio()).isFalse();
        }

        @Test
        @DisplayName("la aclaración del informe de calibración de la empresa va y vuelve en el documento; uno anterior a"
                + " V73, sin la clave, se lee con ella nula y la misma versión")
        void laAclaracionDeCalibracion() {
            ReportDocument base = completo();
            ReportDocument.Empresa e = base.empresa();
            ReportDocument conAclaracion = new ReportDocument(base.version(), base.orden(), base.cliente(),
                    base.equipo(), base.verificaciones(),
                    new ReportDocument.Empresa(e.nombre(), e.nit(), e.direccion(), e.ciudad(), e.movil(), e.garantia(),
                            e.aclaracion(), e.codigoInforme(), e.huellaDelLogo(), "Calibración por comparación."),
                    base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(), base.patrones());
            ServiceReport reporte = cerrado(conAclaracion);
            adapter.save(reporte);

            assertThat(adapter.findById(reporte.getId()).orElseThrow().getDocumento()).isEqualTo(conAclaracion);
            assertThat(jdbcTemplate.queryForObject("SELECT t_documento #>> '{empresa,aclaracionCalibracion}'"
                    + " FROM reporte_servicio WHERE k_id_reporte_servicio = ?", String.class, reporte.getId()))
                    .isEqualTo("Calibración por comparación.");

            jdbcTemplate.update("UPDATE reporte_servicio SET t_documento = t_documento #- '{empresa,aclaracionCalibracion}'"
                    + " WHERE k_id_reporte_servicio = ?", reporte.getId());
            ReportDocument anterior = adapter.findById(reporte.getId()).orElseThrow().getDocumento();

            assertThat(anterior.empresa().aclaracionCalibracion()).isNull();
            assertThat(anterior.empresa().aclaracion()).isEqualTo(e.aclaracion());
            assertThat(anterior.version()).isEqualTo(ReportDocument.VERSION);
        }

        /**
         * Un cerrado congelado antes de V73, de cualquier versión, no trae la clave. Se lee con ella nula, conserva su
         * versión y lo demás, y al volver a guardarse —cada guardado reescribe {@code t_documento}— no se inventa un
         * texto: la clave vuelve con {@code null}, como cualquier otro componente nulo del registro.
         */
        @ParameterizedTest(name = "versión {0}")
        @ValueSource(ints = {1, 2, 3, 4})
        @DisplayName("un cerrado anterior a V73 se lee y se vuelve a guardar sin aclaración del informe de calibración"
                + " y con su versión (V73)")
        void anteriorAV73SeVuelveAGuardarIgual(int version) {
            ServiceReport reporte = cerrado(completo());
            adapter.save(reporte);
            jdbcTemplate.update("UPDATE reporte_servicio SET t_documento = jsonb_set(t_documento"
                    + " #- '{empresa,aclaracionCalibracion}', '{version}', to_jsonb(?::int))"
                    + " WHERE k_id_reporte_servicio = ?", version, reporte.getId());

            ServiceReport leido = adapter.findById(reporte.getId()).orElseThrow();
            adapter.save(leido);
            ServiceReport releido = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(leido.getDocumento().version()).isEqualTo(version);
            assertThat(leido.getDocumento().empresa().aclaracionCalibracion()).isNull();
            assertThat(releido.getDocumento()).isEqualTo(leido.getDocumento());
            assertThat(releido.getDocumento().empresa()).isEqualTo(new ReportDocument.Empresa("Ejemplo S.A.S.", null,
                    null, null, null, "Garantía", null, "FT-2", "a".repeat(64), null));
            // Medido el 2026-12-11: el mapper escribe los componentes nulos, así que la clave vuelve, pero con null.
            assertThat(jdbcTemplate.queryForObject("SELECT coalesce(jsonb_typeof(t_documento -> 'empresa'"
                    + " -> 'aclaracionCalibracion'), 'ausente') FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                    String.class, reporte.getId())).isEqualTo("null");
            assertThat(jdbcTemplate.queryForObject("SELECT (t_documento ->> 'version')::int FROM reporte_servicio"
                    + " WHERE k_id_reporte_servicio = ?", Integer.class, reporte.getId())).isEqualTo(version);
        }

        @Test
        @DisplayName("un cerrado con diez correos congelados se lee y se vuelve a guardar con los diez (V72)")
        void diezCorreosCongeladosSeQuedan() {
            List<String> diez = java.util.stream.IntStream.rangeClosed(1, 10)
                    .mapToObj(i -> "correo" + i + "@clinica.co").toList();
            ReportDocument base = completo();
            ReportDocument conDiez = new ReportDocument(base.version(), base.orden(),
                    new ReportDocument.Cliente("Clínica del Norte", "900.111.222-3", "Sede Norte", "Calle 1",
                            "Ciudad", "Urgencias", List.of("Ana"), List.of("601 1"), diez),
                    base.equipo(), base.verificaciones(), base.empresa(), base.ingeniero(),
                    base.huellaFirmaIngeniero(), base.pasos(), base.patrones());
            ServiceReport reporte = cerrado(conDiez);
            adapter.save(reporte);

            // Ida y vuelta por el mapper: se lee del JSON y se vuelve a escribir, como en cada guardado.
            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();
            adapter.save(recuperado);

            assertThat(recuperado.getDocumento().cliente().correos()).isEqualTo(diez);
            assertThat(jdbcTemplate.queryForObject("SELECT jsonb_array_length(t_documento -> 'cliente' -> 'correos')"
                    + " FROM reporte_servicio WHERE k_id_reporte_servicio = ?", Integer.class, reporte.getId()))
                    .isEqualTo(10);
            // Lo que se muestra no se guarda: no es parte del documento.
            assertThat(jdbcTemplate.queryForObject("SELECT jsonb_exists(t_documento -> 'cliente', 'correosVisibles')"
                    + " FROM reporte_servicio WHERE k_id_reporte_servicio = ?", Boolean.class, reporte.getId()))
                    .isFalse();
        }

        @Test
        @DisplayName("un documento congelado antes de V57, con el voltaje entero, se sigue leyendo; y uno con 1,5 V vuelve igual")
        void voltajeEnteroYDecimal() {
            ServiceReport reporte = cerrado(completo());
            adapter.save(reporte);
            // Asi lo guardaba la base antes de V57: el voltaje como entero JSON.
            jdbcTemplate.update("UPDATE reporte_servicio SET t_documento = jsonb_set(t_documento, '{equipo,voltaje}', '115'::jsonb)"
                    + " WHERE k_id_reporte_servicio = ?", reporte.getId());

            assertThat(adapter.findById(reporte.getId()).orElseThrow().getDocumento().equipo().voltaje())
                    .isEqualByComparingTo("115");

            jdbcTemplate.update("UPDATE reporte_servicio SET t_documento = jsonb_set(t_documento, '{equipo,voltaje}', '1.50'::jsonb)"
                    + " WHERE k_id_reporte_servicio = ?", reporte.getId());

            assertThat(adapter.findById(reporte.getId()).orElseThrow().getDocumento().equipo().voltaje())
                    .isEqualByComparingTo("1.5");
        }

        @Test
        @DisplayName("solo los cerrados sin documento quedan por congelar")
        void porCongelar() {
            ServiceReport conDocumento = cerrado(completo());
            adapter.save(conDocumento);
            ServiceReport viejo = cerrado(completo());
            adapter.save(viejo);
            jdbcTemplate.update("UPDATE reporte_servicio SET t_documento = NULL WHERE k_id_reporte_servicio = ?",
                    viejo.getId());

            assertThat(adapter.findFinishedWithoutDocument()).extracting(ServiceReport::getId)
                    .containsExactly(viejo.getId());
        }

        @Test
        @DisplayName("uno congelado tarde vuelve con su marca: que se sepa que no es la copia del día del servicio")
        void tardio() {
            ServiceReport viejo = cerrado(completo());
            adapter.save(viejo);
            jdbcTemplate.update("UPDATE reporte_servicio SET t_documento = NULL WHERE k_id_reporte_servicio = ?",
                    viejo.getId());
            ServiceReport porCongelar = adapter.findById(viejo.getId()).orElseThrow();

            porCongelar.freezeLate(completo());
            adapter.save(porCongelar);

            ServiceReport recuperado = adapter.findById(viejo.getId()).orElseThrow();
            assertThat(recuperado.isDocumentoTardio()).isTrue();
            assertThat(recuperado.getDocumento()).isEqualTo(completo());
        }

        @Test
        @DisplayName("la base impide un borrador con documento, o uno tardío sin él")
        void laBaseLoImpide() {
            Alcance alcance = unAlcance();
            ServiceReport borrador = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(borrador);

            assertThatThrownBy(() -> jdbcTemplate.update(
                            "UPDATE reporte_servicio SET t_documento = '{}'::jsonb WHERE k_id_reporte_servicio = ?",
                            borrador.getId()))
                    .isInstanceOf(DataIntegrityViolationException.class);
            ServiceReport cerrado = cerrado(completo());
            adapter.save(cerrado);
            assertThatThrownBy(() -> jdbcTemplate.update("UPDATE reporte_servicio SET t_documento = NULL,"
                            + " b_documento_tardio = true WHERE k_id_reporte_servicio = ?", cerrado.getId()))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        @DisplayName("cada versión del logo se guarda una vez, y se recupera por su huella")
        void elLogo() {
            DocumentImage logo =
                    new DocumentImage(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 9}, "image/png");

            logos.store(logo);
            logos.store(new DocumentImage(logo.contenido(), "image/png"));

            assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM imagen_documento", Integer.class))
                    .isEqualTo(1);
            assertThat(logos.find(logo.huella())).contains(logo);
            assertThat(logos.find("b".repeat(64))).isEmpty();
        }
    }

    @Nested
    @DisplayName("La firma de quien recibe (V39)")
    class LaFirmaDeQuienRecibe {

        @Autowired private DocumentImageStoreAdapter imagenes;

        private static final DocumentImage FIRMA = DocumentImage.firma(
                new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 11});
        private static final Handover ANA = new Handover("Ana Pérez", "52123456", "Jefe de enfermeria");

        private ServiceReport cerrado() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.now());
            return reporte;
        }

        @Test
        @DisplayName("firmado después de cerrar, vuelve con quién firmó, su huella y cuándo")
        void idaYVuelta() {
            ServiceReport reporte = cerrado();
            adapter.save(reporte);
            ServiceReport aFirmar = adapter.findById(reporte.getId()).orElseThrow();
            imagenes.store(FIRMA);
            aFirmar.signReceipt(ANA, FIRMA.huella(), java.time.LocalDateTime.of(2026, 10, 17, 9, 30, 15));
            adapter.save(aFirmar);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getFirmaRecibe()).isEqualTo(new ReceiptSignature(FIRMA.huella(),
                    java.time.LocalDateTime.of(2026, 10, 17, 9, 30, 15)));
            assertThat(recuperado.getRecibe()).isEqualTo(ANA);
            assertThat(imagenes.find(recuperado.getFirmaRecibe().huella())).contains(FIRMA);
        }

        @Test
        @DisplayName("sin firmar vuelve sin firma")
        void sinFirmar() {
            ServiceReport reporte = cerrado();
            adapter.save(reporte);

            assertThat(adapter.findById(reporte.getId()).orElseThrow().getFirmaRecibe()).isNull();
        }

        /** Quien recibe con su nombre escrito: desde V59 va en el documento y no en una columna. */
        private static final String RECIBE_ANA = "t_contenido = jsonb_set(t_contenido, '{recibe}',"
                + " '{\"nombre\": \"Ana\", \"cedula\": null, \"cargo\": null}')";

        @Test
        @DisplayName("la base impide una firma sin imagen guardada, sin fecha o sin nombre")
        void laBaseLoImpide() {
            ServiceReport reporte = cerrado();
            adapter.save(reporte);
            imagenes.store(FIRMA);

            // Una huella que no está en imagen_documento.
            assertThatThrownBy(() -> jdbcTemplate.update("UPDATE reporte_servicio SET " + RECIBE_ANA + ","
                            + " k_huella_firma_recibe = ?, f_firma_recibe = now() WHERE k_id_reporte_servicio = ?",
                            "c".repeat(64), reporte.getId()))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> jdbcTemplate.update("UPDATE reporte_servicio SET " + RECIBE_ANA + ","
                            + " k_huella_firma_recibe = ? WHERE k_id_reporte_servicio = ?",
                            FIRMA.huella(), reporte.getId()))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> jdbcTemplate.update("UPDATE reporte_servicio SET k_huella_firma_recibe = ?,"
                            + " f_firma_recibe = now() WHERE k_id_reporte_servicio = ?",
                            FIRMA.huella(), reporte.getId()))
                    .isInstanceOf(DataIntegrityViolationException.class);
            // Una fecha sin firma tampoco.
            assertThatThrownBy(() -> jdbcTemplate.update("UPDATE reporte_servicio SET f_firma_recibe = now()"
                            + " WHERE k_id_reporte_servicio = ?", reporte.getId()))
                    .isInstanceOf(DataIntegrityViolationException.class);
            // Y con todo, entra: lo de arriba falla por lo que dice y no por otra cosa.
            assertThat(jdbcTemplate.update("UPDATE reporte_servicio SET " + RECIBE_ANA + ","
                            + " k_huella_firma_recibe = ?, f_firma_recibe = now() WHERE k_id_reporte_servicio = ?",
                    FIRMA.huella(), reporte.getId())).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Al guardar y recuperar")
    class IdaYVuelta {

        @Test
        @DisplayName("el reporte vuelve con sus siete campos, el estado y la fecha de cierre")
        void idaYVuelta() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.fill("No enciende", "Fuente quemada", "Cambio de fuente", "Queda en prueba",
                    "Sobretension", "Fuente 12 V", ServiceResult.OPERATIVO_CON_RESTRICCIONES);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.now());
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getIdOrdenTrabajo()).isEqualTo(alcance.orden());
            assertThat(recuperado.getIdEquipoCliente()).isEqualTo(alcance.equipo());
            assertThat(recuperado.getEstado()).isEqualTo(ReportState.FINALIZADO);
            assertThat(recuperado.getFallaReportada()).isEqualTo("No enciende");
            assertThat(recuperado.getDiagnostico()).isEqualTo("Fuente quemada");
            assertThat(recuperado.getProcedimientos()).isEqualTo("Cambio de fuente");
            assertThat(recuperado.getObservaciones()).isEqualTo("Queda en prueba");
            // La causa y los repuestos del correctivo, de V24.
            assertThat(recuperado.getCausa()).isEqualTo("Sobretension");
            assertThat(recuperado.getRepuestos()).isEqualTo("Fuente 12 V");
            assertThat(recuperado.getResultado())
                    .isEqualTo(ServiceResult.OPERATIVO_CON_RESTRICCIONES);
            assertThat(recuperado.getFinalizado()).isNotNull();
            assertThat(recuperado.isEstadoActivo()).isTrue();
        }

        @Test
        @DisplayName("un borrador vacio vuelve vacio, sin inventarse nada")
        void unBorradorVacio() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getEstado()).isEqualTo(ReportState.BORRADOR);
            assertThat(recuperado.getResultado()).isNull();
            assertThat(recuperado.getFinalizado()).isNull();
            assertThat(recuperado.getFallaReportada()).isNull();
            assertThat(recuperado.lecturasActivas()).isEmpty();
        }

        @Test
        @DisplayName("rehidratar no resucita eventos: lo que se leyo de la base no ocurrio ahora")
        void rehidratarNoEmite() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(reporte);

            assertThat(adapter.findById(reporte.getId()).orElseThrow().pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("las lecturas vuelven con su punto, su numero y sus dos valores")
        void lasLecturasVuelvenCompletas() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.recordVerification(List.of(
                    VerificationReading.of(alcance.verificacion(), alcance.punto(), 1, new BigDecimal("50"),
                            new BigDecimal("50.2")),
                    VerificationReading.of(alcance.verificacion(), alcance.punto(), 2, new BigDecimal("50"),
                            new BigDecimal("49.8"))));
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.lecturasActivas()).hasSize(2);
            assertThat(recuperado.lecturasActivas())
                    .extracting(VerificationReading::idPuntoVerificacion)
                    .containsOnly(alcance.punto());
            assertThat(recuperado.lecturasActivas())
                    .extracting(VerificationReading::valorEquipo)
                    .containsExactlyInAnyOrder(
                            new BigDecimal("50.2000"), new BigDecimal("49.8000"));
        }

        @Test
        @DisplayName("una lectura sin punto vuelve sin punto: es la modalidad variable")
        void unaLecturaSinPunto() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.recordVerification(List.of(VerificationReading.of(
                    alcance.verificacion(), null, 1,
                    new BigDecimal("1"), new BigDecimal("1.1"))));
            adapter.save(reporte);

            assertThat(adapter.findById(reporte.getId()).orElseThrow()
                            .lecturasActivas().getFirst().idPuntoVerificacion())
                    .isNull();
        }
    }

    @Nested
    @DisplayName("Los patrones de cada verificacion (V30)")
    class ElPatron {

        private UUID unPatronEnElCatalogo() {
            UUID patron = UUID.randomUUID();
            jdbcTemplate.update(
                    "INSERT INTO equipo_patron (k_id_equipo_patron, n_nombre, n_marca, k_serie, n_certificado,"
                            + " f_vencimiento_certificado)"
                            + " VALUES (?, 'Juego de pesas', 'Kern', ?, 'CAL-2026-0412', '2027-04-30')",
                    patron, "KF1-" + unico());

            return patron;
        }

        @Test
        @DisplayName("los patrones vuelven por su verificacion y su identificador: la ficha no es del reporte (V51)")
        void vuelvenPorSuIdentificador() {
            Alcance alcance = unAlcance();
            UUID pesas = unPatronEnElCatalogo();
            UUID termometro = unPatronEnElCatalogo();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.useReferenceStandard(alcance.verificacion(), pesas);
            reporte.useReferenceStandard(alcance.verificacion(), termometro);
            adapter.save(reporte);

            assertThat(adapter.findById(reporte.getId()).orElseThrow().patronesActivos())
                    .extracting(VerificationStandard::idVerificacion, VerificationStandard::idEquipoPatron)
                    .containsExactlyInAnyOrder(
                            tuple(alcance.verificacion(), pesas), tuple(alcance.verificacion(), termometro));
        }

        @Test
        @DisplayName("sin patrones vuelve sin patrones")
        void sinPatrones() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(reporte);

            assertThat(adapter.findById(reporte.getId()).orElseThrow().getPatrones()).isEmpty();
        }

        @Test
        @DisplayName("quitar uno lo saca del documento, y volver a ponerlo lo devuelve (V59: solo lo vigente)")
        void quitarYVolver() {
            Alcance alcance = unAlcance();
            UUID patron = unPatronEnElCatalogo();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.useReferenceStandard(alcance.verificacion(), patron);
            adapter.save(reporte);

            ServiceReport leido = adapter.findById(reporte.getId()).orElseThrow();
            leido.removeReferenceStandard(alcance.verificacion(), patron);
            adapter.save(leido);
            assertThat(enElDocumento(reporte.getId(), "patrones")).isZero();
            assertThat(adapter.findById(reporte.getId()).orElseThrow().patronesActivos()).isEmpty();

            ServiceReport otraVez = adapter.findById(reporte.getId()).orElseThrow();
            otraVez.useReferenceStandard(alcance.verificacion(), patron);
            adapter.save(otraVez);
            assertThat(enElDocumento(reporte.getId(), "patrones")).isEqualTo(1);
        }

    }

    @Nested
    @DisplayName("El ingreso, los accesorios y quien recibe (V31)")
    class LaRecepcion {

        @Test
        @DisplayName("todo va y vuelve, y los accesorios sustituidos salen del documento (V59: solo lo vigente)")
        void idaYVuelta() {
            Alcance alcance = unAlcance();
            ServiceReport abierto = ServiceReport.open(alcance.orden(), alcance.equipo());
            // Quien recibe escrito en el borrador: solo los de antes del 2026-12-15 lo tienen, y se conserva.
            ServiceReport reporte = ServiceReport.rehydrate(abierto.getId(), alcance.orden(), alcance.equipo(),
                    ReportState.BORRADOR, null, null, null, null, null, null, List.of(),
                    new IntakeCheck(IntakeState.NO_CONFORME, "Carcasa rayada"),
                    new IntakeCheck(IntakeState.NO_APLICA, null),
                    List.of(ReportAccessory.of(1, "Sonda", true, null),
                            ReportAccessory.of(2, "Cable", false, "Pelado")),
                    new Handover("Ana Pérez", "52123456", "Jefe de enfermeria"), null, null, List.of(), List.of(),
                    true, null, false);
            adapter.save(reporte);

            ServiceReport leido = adapter.findById(reporte.getId()).orElseThrow();
            assertThat(leido.getIngresoFisico()).isEqualTo(new IntakeCheck(IntakeState.NO_CONFORME, "Carcasa rayada"));
            assertThat(leido.getIngresoOperativo()).isEqualTo(new IntakeCheck(IntakeState.NO_APLICA, null));
            assertThat(leido.accesoriosActivos())
                    .extracting(ReportAccessory::orden, ReportAccessory::nombre, ReportAccessory::conforme)
                    .containsExactly(tuple(1, "Sonda", true), tuple(2, "Cable", false));
            assertThat(leido.getRecibe()).isEqualTo(new Handover("Ana Pérez", "52123456", "Jefe de enfermeria"));

            leido.recordIntake(leido.getIngresoFisico(), leido.getIngresoOperativo(),
                    List.of(ReportAccessory.of(1, "Brazalete", true, null)));
            adapter.save(leido);

            assertThat(enElDocumento(reporte.getId(), "accesorios")).isEqualTo(1);
            assertThat(adapter.findById(reporte.getId()).orElseThrow().accesoriosActivos())
                    .extracting(ReportAccessory::nombre).containsExactly("Brazalete");
        }

        @Test
        @DisplayName("sin registrar vuelve todo nulo y sin accesorios")
        void sinRegistrar() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(reporte);

            ServiceReport leido = adapter.findById(reporte.getId()).orElseThrow();
            assertThat(leido.getIngresoFisico()).isNull();
            assertThat(leido.getIngresoOperativo()).isNull();
            assertThat(leido.getAccesorios()).isEmpty();
            assertThat(leido.getRecibe()).isNull();
        }

    }

    @Nested
    @DisplayName("El avance por orden (2026-10-16)")
    class ElAvance {

        private ServiceReport cerrado(Alcance alcance) {
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.now());

            return reporte;
        }

        @Test
        @DisplayName("cuenta equipos con reporte vivo cerrado o en borrador, y no los retirados")
        void cuentaLoVivo() {
            // A: un cerrado que se retiro y su sustituto cerrado. Es un equipo, no dos.
            Alcance a = unAlcance();
            ServiceReport retirado = cerrado(a);
            retirado.deactivate();
            adapter.save(retirado);
            adapter.save(cerrado(a));
            // B: un borrador.
            Alcance b = unAlcance();
            adapter.save(ServiceReport.open(b.orden(), b.equipo()));
            // C: solo un retirado: para quien lee, la orden no tiene reportes.
            Alcance c = unAlcance();
            ServiceReport soloRetirado = ServiceReport.open(c.orden(), c.equipo());
            soloRetirado.deactivate();
            adapter.save(soloRetirado);

            List<WorkOrderReportProgress> avance = adapter.progressByWorkOrder();

            assertThat(avance).containsExactlyInAnyOrder(
                    new WorkOrderReportProgress(a.orden(), 1, 0),
                    new WorkOrderReportProgress(b.orden(), 0, 1));
        }
    }

    @Nested
    @DisplayName("El numero (V28)")
    class ElNumero {

        @Test
        @DisplayName("un numero ocupado se reconoce, en mayusculas o no, y uno libre no")
        void numeroOcupado() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(reporte);

            assertThat(adapter.numberTaken(reporte.numero())).isTrue();
            assertThat(adapter.numberTaken(reporte.numero().toLowerCase())).isTrue();
            String otro = reporte.numero().startsWith("0") ? "1" + reporte.numero().substring(1)
                    : "0" + reporte.numero().substring(1);
            assertThat(adapter.numberTaken(otro)).isFalse();
        }

        @Test
        @DisplayName("la base no deja dos reportes con el mismo numero, ni aunque uno este retirado")
        void numeroUnico() {
            Alcance alcance = unAlcance();
            ServiceReport primero = ServiceReport.open(alcance.orden(), alcance.equipo());
            primero.deactivate();
            adapter.save(primero);
            // Mismo prefijo de seis caracteres, resto distinto.
            String mismoPrefijo = primero.getId().toString().substring(0, 6)
                    + (primero.getId().toString().charAt(6) == '0' ? "1" : "0")
                    + primero.getId().toString().substring(7);

            assertThatThrownBy(() -> jdbcTemplate.update(
                            "INSERT INTO reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo,"
                                    + " k_id_equipo_cliente, t_estado_reporte) VALUES (?, ?, ?, 'BORRADOR')",
                            UUID.fromString(mismoPrefijo), alcance.orden(), alcance.equipo()))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Nested
    @DisplayName("Al guardar dos veces")
    class AlGuardarDosVeces {

        @Test
        @DisplayName("no duplica las lecturas ni la fila: el adaptador lee la fila antes de volcar")
        void noDuplicaLasLecturas() {
            // Sin la lectura previa, el mapper construiria una entidad nueva en cada guardado y
            // Hibernate insertaria las lecturas otra vez. Le paso al adaptador de clientes con sus
            // contactos y al de ordenes con su alcance.
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.recordVerification(List.of(VerificationReading.of(
                    alcance.verificacion(), alcance.punto(), 1, new BigDecimal("50"), new BigDecimal("50.2"))));
            adapter.save(reporte);

            adapter.save(reporte);

            assertThat(enElDocumento(reporte.getId(), "lecturas")).isEqualTo(1);
        }

        @Test
        @DisplayName("una lectura corregida sustituye a la anterior en el documento (V59: solo lo vigente)")
        void laLecturaCorregidaSeRetira() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.recordVerification(List.of(VerificationReading.of(
                    alcance.verificacion(), alcance.punto(), 1, new BigDecimal("50"), new BigDecimal("50.2"))));
            adapter.save(reporte);

            reporte.recordVerification(List.of(VerificationReading.of(
                    alcance.verificacion(), alcance.punto(), 1, new BigDecimal("50"), new BigDecimal("51.9"))));
            adapter.save(reporte);

            // Una: la corregida no se guarda. Hasta V59 se quedaba retirada en su fila; decidido por el
            // usuario que el documento solo lleve lo vigente.
            assertThat(enElDocumento(reporte.getId(), "lecturas")).isEqualTo(1);
            assertThat(adapter.findById(reporte.getId()).orElseThrow()
                            .lecturasActivas().getFirst().valorEquipo())
                    .isEqualByComparingTo(new BigDecimal("51.9"));
        }

        @Test
        @DisplayName("cerrar un borrador guardado actualiza su fila, no crea otra")
        void cerrarActualizaLaFila() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(reporte);

            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.now());
            adapter.save(reporte);

            Integer filas = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM reporte_servicio WHERE k_id_orden_trabajo = ?",
                    Integer.class, alcance.orden());
            assertThat(filas).isEqualTo(1);
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT t_estado_reporte FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            String.class, reporte.getId()))
                    .isEqualTo("FINALIZADO");
        }

        @Test
        @DisplayName("retirar el reporte apaga su fila y sus lecturas se quedan")
        void retirarApagaLaFila() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.recordVerification(List.of(VerificationReading.of(
                    alcance.verificacion(), alcance.punto(), 1, new BigDecimal("50"), new BigDecimal("50.2"))));
            adapter.save(reporte);

            reporte.deactivate();
            adapter.save(reporte);

            assertThat(jdbcTemplate.queryForObject(
                            "SELECT b_estado_activo FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            Boolean.class, reporte.getId()))
                    .isFalse();
            assertThat(enElDocumento(reporte.getId(), "lecturas")).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Al consultar")
    class AlConsultar {

        @Test
        @DisplayName("los reportes de una orden salen todos, retirados incluidos")
        void porOrden() {
            Alcance alcance = unAlcance();
            ServiceReport primero = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(primero);
            primero.deactivate();
            adapter.save(primero);
            ServiceReport segundo = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(segundo);

            assertThat(adapter.findByWorkOrder(alcance.orden())).hasSize(2);
        }

        @Test
        @DisplayName("el reporte vivo de un equipo en una orden es uno solo")
        void elVivoEsUnoSolo() {
            Alcance alcance = unAlcance();
            ServiceReport retirado = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(retirado);
            retirado.deactivate();
            adapter.save(retirado);
            ServiceReport vivo = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(vivo);

            assertThat(adapter.findActiveByWorkOrderAndEquipment(alcance.orden(), alcance.equipo()))
                    .get()
                    .extracting(ServiceReport::getId)
                    .isEqualTo(vivo.getId());
        }

        @Test
        @DisplayName("sin reporte vivo la consulta no devuelve nada, y no es un error")
        void sinReporteVivo() {
            Alcance alcance = unAlcance();

            assertThat(adapter.findActiveByWorkOrderAndEquipment(alcance.orden(), alcance.equipo()))
                    .isEmpty();
        }

        @Test
        @DisplayName("el historial de un equipo son sus reportes, que es la base de la hoja de vida")
        void porEquipo() {
            Alcance alcance = unAlcance();
            adapter.save(ServiceReport.open(alcance.orden(), alcance.equipo()));

            assertThat(adapter.findByEquipment(alcance.equipo())).hasSize(1);
            assertThat(adapter.findByEquipment(UUID.randomUUID())).isEmpty();
        }
    }

    @Nested
    @DisplayName("Los pasos del protocolo, desde V22")
    class LosPasos {

        /** Un protocolo de verdad en la base: el paso lleva una foránea a él. */
        private UUID unProtocolo(String nombre) {
            UUID id = UUID.randomUUID();
            jdbcTemplate.update(
                    "INSERT INTO protocolo (k_id_protocolo, n_nombre, n_clave, t_descripcion) VALUES (?, ?, ?, 'D')",
                    id, nombre, nombre.toLowerCase() + " " + System.nanoTime());

            return id;
        }

        @Test
        @DisplayName("se guardan al abrir, uno por protocolo, y vuelven pendientes (V51: sin texto ni posicion)")
        void idaYVuelta() {
            Alcance alcance = unAlcance();
            UUID electrico = unProtocolo("Eléctrico");
            UUID limpieza = unProtocolo("Limpieza");
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo(), List.of(
                    ReportStep.pending(electrico), ReportStep.pending(limpieza)));
            adapter.save(reporte);

            assertThat(adapter.findById(reporte.getId()).orElseThrow().getPasos())
                    .extracting(ReportStep::idProtocolo, ReportStep::estado)
                    .containsExactlyInAnyOrder(
                            org.assertj.core.groups.Tuple.tuple(electrico, StepState.PENDIENTE),
                            org.assertj.core.groups.Tuple.tuple(limpieza, StepState.PENDIENTE));
        }

        @Test
        @DisplayName("marcar un paso se guarda sobre el mismo paso, sin duplicarlo")
        void marcarPersiste() {
            Alcance alcance = unAlcance();
            UUID bateria = unProtocolo("Batería");
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo(), List.of(
                    ReportStep.pending(bateria)));
            adapter.save(reporte);

            ServiceReport leido = adapter.findById(reporte.getId()).orElseThrow();
            leido.markStep(bateria, StepState.NO_APLICA, "No tiene batería");
            adapter.save(leido);

            assertThat(enElDocumento(reporte.getId(), "pasos"))
                    .describedAs("un paso por protocolo: marcarlo lo pone al dia, no lo repite")
                    .isEqualTo(1);
            assertThat(adapter.findById(reporte.getId()).orElseThrow().getPasos().getFirst())
                    .extracting(ReportStep::estado, ReportStep::nota)
                    .containsExactly(StepState.NO_APLICA, "No tiene batería");
        }
    }

    // ---------------------------------------------------------------------------
    @Nested
    @DisplayName("La seccion de calibracion del contenido (version 2)")
    class LaCalibracion {

        private final UUID parametro = UUID.randomUUID();
        private final UUID unidad = UUID.randomUUID();
        private final UUID punto = UUID.randomUUID();
        private final UUID patron = UUID.randomUUID();

        private com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy unaCopia(
                UUID id, boolean desdeOrden) {
            return new com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy(
                    id, unidad, desdeOrden, LocalDate.of(2026, 12, 8), "Termometro patron", "Fluke", "S-1", "CAL-9",
                    LocalDate.of(2027, 6, 1), "9100", "TP-01", "-20 a 120 C", "0.01", LocalDate.of(2026, 5, 2),
                    "Metrolab", new java.math.BigDecimal("0.3"), new java.math.BigDecimal("2"));
        }

        private ServiceReport unaCalibracion(Alcance alcance) {
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.recordConditions(new com.malphasos.malphasos.report.domain.serviceReport.calibration
                    .AmbientConditions(new java.math.BigDecimal("20.1"), new java.math.BigDecimal("20.3"),
                            new java.math.BigDecimal("55"), new java.math.BigDecimal("56"), new java.math.BigDecimal("1013")));
            reporte.useCalibrationStandard(parametro, unidad, unaCopia(patron, false));
            reporte.recordCalibration(parametro, unidad, new java.math.BigDecimal("0.1"), List.of(
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(punto, null, List.of(
                            new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading(
                                    2, new java.math.BigDecimal("20.2")),
                            new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading(
                                    1, new java.math.BigDecimal("20.1"))))));

            return reporte;
        }

        @Test
        @DisplayName("condiciones, resolucion, patron copiado y lecturas vuelven iguales, en un documento version 2")
        void idaYVuelta() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = unaCalibracion(alcance);
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getCalibracion()).isEqualTo(reporte.getCalibracion());
            assertThat(recuperado.esDeCalibracion()).isTrue();
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT t_contenido ->> 'version' FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            String.class, reporte.getId()))
                    .isEqualTo("2");
            // Lo calculado no se guarda: ni error, ni desviacion, ni incertidumbre, ni conformidad.
            String json = jdbcTemplate.queryForObject(
                    "SELECT t_contenido::text FROM reporte_servicio WHERE k_id_reporte_servicio = ?", String.class,
                    reporte.getId());
            assertThat(json).doesNotContain("conforme").doesNotContain("desviacion").doesNotContain("error");
            // Sin tomas del patrón la clave no se escribe: el punto se guarda igual que antes del 2026-12-15.
            assertThat(json).doesNotContain("lecturasPatron");
        }

        @Test
        @DisplayName("las lecturas del patron de cada toma vuelven iguales, a medias, negativas y sin las del equipo,"
                + " en un documento que sigue en la version 2")
        void lasTomasDelPatron() {
            Alcance alcance = unAlcance();
            UUID soloPatron = UUID.randomUUID();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.recordCalibration(parametro, unidad, new java.math.BigDecimal("0.1"), List.of(
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(punto, null,
                            List.of(lectura(1, "20.4"), lectura(3, "20.5")),
                            List.of(lectura(2, "-0.5"), lectura(1, "19.4"))),
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(soloPatron, null,
                            List.of(), List.of(lectura(1, "-18.25")))));
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getCalibracion().diceLoMismoQue(reporte.getCalibracion())).isTrue();
            var parametroRecuperado = recuperado.getCalibracion().parametro(parametro).orElseThrow();
            assertThat(parametroRecuperado.punto(punto).orElseThrow().lecturasPatron())
                    .extracting(com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading::secuencia)
                    .containsExactly(1, 2);
            assertThat(parametroRecuperado.punto(soloPatron).orElseThrow().lecturas()).isEmpty();
            assertThat(parametroRecuperado.punto(soloPatron).orElseThrow().lecturasPatron().getFirst().valor())
                    .isEqualByComparingTo("-18.25");
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT t_contenido ->> 'version' FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            String.class, reporte.getId()))
                    .describedAs("la clave nueva es opcional: la version no cambia")
                    .isEqualTo("2");
        }

        @Test
        @DisplayName("un contenido en la base sin la clave de las tomas del patron, con ella nula o vacia, se lee con la"
                + " lista vacia y las lecturas del equipo intactas")
        void contenidoDeAntes() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.recordCalibration(parametro, unidad, new java.math.BigDecimal("0.1"), List.of(
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(punto, null,
                            List.of(lectura(1, "20.4"), lectura(2, "20.5")),
                            List.of(lectura(1, "19.4"), lectura(2, "19.5")))));
            adapter.save(reporte);
            String clave = "t_contenido -> 'calibracion' -> 'parametros' -> 0 -> 'puntos' -> 0";
            // La clave está escrita: lo que sigue la cambia de verdad.
            assertThat(jdbcTemplate.queryForObject("SELECT jsonb_array_length(" + clave + " -> 'lecturasPatron')"
                    + " FROM reporte_servicio WHERE k_id_reporte_servicio = ?", Integer.class, reporte.getId()))
                    .isEqualTo(2);

            // Cada cambio, con lo que la base guarda después: sin la clave, nula y vacía.
            java.util.Map<String, String> cambios = new java.util.LinkedHashMap<>();
            cambios.put("t_contenido #- '{calibracion,parametros,0,puntos,0,lecturasPatron}'", "sin clave");
            cambios.put("jsonb_set(t_contenido, '{calibracion,parametros,0,puntos,0,lecturasPatron}', 'null'::jsonb)",
                    "null");
            cambios.put("jsonb_set(t_contenido, '{calibracion,parametros,0,puntos,0,lecturasPatron}', '[]'::jsonb)",
                    "[]");
            for (var entrada : cambios.entrySet()) {
                String cambio = entrada.getKey();
                jdbcTemplate.update("UPDATE reporte_servicio SET t_contenido = " + cambio
                        + " WHERE k_id_reporte_servicio = ?", reporte.getId());
                assertThat(jdbcTemplate.queryForObject("SELECT COALESCE((" + clave + " -> 'lecturasPatron')::text,"
                                + " 'sin clave') FROM reporte_servicio WHERE k_id_reporte_servicio = ?", String.class,
                        reporte.getId())).as(cambio).isEqualTo(entrada.getValue());

                var leido = adapter.findById(reporte.getId()).orElseThrow().getCalibracion().parametros().getFirst()
                        .puntos().getFirst();

                assertThat(leido.lecturasPatron()).as(cambio).isEmpty();
                assertThat(leido.lecturas()).as(cambio)
                        .extracting(com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading::secuencia)
                        .containsExactly(1, 2);
                assertThat(leido.lecturaPatron()).as(cambio).isNull();
            }
        }

        @Test
        @DisplayName("la lectura del patron de un punto libre vuelve igual, tambien sin lecturas y negativa (V71)")
        void laLecturaDelPatron() {
            Alcance alcance = unAlcance();
            UUID soloPatron = UUID.randomUUID();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.recordCalibration(parametro, unidad, new java.math.BigDecimal("0.1"), List.of(
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(punto,
                            new java.math.BigDecimal("19.4"), List.of(
                                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading(
                                            1, new java.math.BigDecimal("20.4")))),
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(soloPatron,
                            new java.math.BigDecimal("-18.25"), List.of())));
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            // El contenido escribe los puntos por su identificador como texto: se compara lo que dicen, no su orden.
            assertThat(recuperado.getCalibracion().diceLoMismoQue(reporte.getCalibracion())).isTrue();
            var parametroRecuperado = recuperado.getCalibracion().parametro(parametro).orElseThrow();
            assertThat(parametroRecuperado.punto(punto).orElseThrow().lecturaPatron()).isEqualByComparingTo("19.4");
            assertThat(parametroRecuperado.punto(soloPatron).orElseThrow().lecturaPatron())
                    .isEqualByComparingTo("-18.25");
            assertThat(parametroRecuperado.punto(soloPatron).orElseThrow().lecturas()).isEmpty();
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT t_contenido ->> 'version' FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            String.class, reporte.getId()))
                    .describedAs("la clave nueva es opcional: la version no cambia")
                    .isEqualTo("2");
            assertThat(jdbcTemplate.queryForList(
                            "SELECT (p ->> 'lecturaPatron')::numeric FROM reporte_servicio,"
                                    + " jsonb_array_elements(t_contenido -> 'calibracion' -> 'parametros' -> 0 -> 'puntos') p"
                                    + " WHERE k_id_reporte_servicio = ?",
                            java.math.BigDecimal.class, reporte.getId()))
                    .usingElementComparator(java.math.BigDecimal::compareTo)
                    .containsExactlyInAnyOrder(new java.math.BigDecimal("19.4"), new java.math.BigDecimal("-18.25"));
        }

        @Test
        @DisplayName("al escribir, la lectura del patron queda en el contenido del punto, sin leer el reporte de vuelta"
                + " (V71)")
        void laLecturaDelPatronSeEscribe() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.recordCalibration(parametro, unidad, new java.math.BigDecimal("0.1"), List.of(
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(punto,
                            new java.math.BigDecimal("-18.25"), List.of(
                                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading(
                                            1, new java.math.BigDecimal("-18.1"))))));

            adapter.save(reporte);

            // Solo SQL: si la escritura la perdiera, leerla de vuelta no podria distinguirlo de una lectura que la pierde.
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT (t_contenido -> 'calibracion' -> 'parametros' -> 0 -> 'puntos' -> 0 ->> 'lecturaPatron')"
                                    + "::numeric FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            java.math.BigDecimal.class, reporte.getId()))
                    .isEqualByComparingTo("-18.25");
        }

        @Test
        @DisplayName("al leer, la lectura del patron que el contenido trae llega al punto, aunque no la escribiera este"
                + " codigo (V71)")
        void laLecturaDelPatronSeLee() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = unaCalibracion(alcance);
            adapter.save(reporte);
            // El contenido se escribe a mano: si la lectura la perdiera, la escritura no podria taparlo.
            jdbcTemplate.update("UPDATE reporte_servicio SET t_contenido = jsonb_set(t_contenido,"
                    + " '{calibracion,parametros,0,puntos,0,lecturaPatron}', '19.4'::jsonb) WHERE k_id_reporte_servicio = ?",
                    reporte.getId());

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            var leido = recuperado.getCalibracion().parametro(parametro).orElseThrow().punto(punto).orElseThrow();
            assertThat(leido.lecturaPatron()).isEqualByComparingTo("19.4");
            assertThat(leido.lecturas()).hasSize(2);
        }

        @Test
        @DisplayName("un punto escrito antes de V71, sin la clave de la lectura del patron, se lee sin ella")
        void sinLaClaveDeLaLecturaDelPatron() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = unaCalibracion(alcance);
            adapter.save(reporte);
            jdbcTemplate.update("UPDATE reporte_servicio SET t_contenido = t_contenido"
                    + " #- '{calibracion,parametros,0,puntos,0,lecturaPatron}' WHERE k_id_reporte_servicio = ?",
                    reporte.getId());
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT jsonb_exists(t_contenido -> 'calibracion' -> 'parametros' -> 0 -> 'puntos' -> 0, 'lecturaPatron')"
                                    + " FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            Boolean.class, reporte.getId()))
                    .isFalse();

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getCalibracion()).isEqualTo(reporte.getCalibracion());
            assertThat(recuperado.getCalibracion().parametro(parametro).orElseThrow().punto(punto).orElseThrow()
                    .lecturaPatron()).isNull();
        }

        @Test
        @DisplayName("el patron copiado conserva su ficha, su incertidumbre, su k y de donde vino")
        void laCopiaDelPatron() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.receiveCalibrationStandardFromWorkOrder(parametro, unidad, unaCopia(patron, true));
            adapter.save(reporte);

            var copia = adapter.findById(reporte.getId()).orElseThrow().getCalibracion().parametro(parametro)
                    .orElseThrow().patron(patron).orElseThrow();

            assertThat(copia).isEqualTo(unaCopia(patron, true));
            assertThat(copia.desdeOrden()).isTrue();
        }

        @Test
        @DisplayName("un reporte sin calibracion no escribe la seccion y vuelve sin ella")
        void sinSeccion() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(reporte);

            assertThat(adapter.findById(reporte.getId()).orElseThrow().getCalibracion()).isNull();
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT t_contenido ->> 'calibracion' FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            String.class, reporte.getId()))
                    .isNull();
        }

        @Test
        @DisplayName("guardar dos veces lo mismo da el mismo documento: los arreglos van en orden fijo")
        void ordenFijo() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = unaCalibracion(alcance);
            reporte.useCalibrationStandard(parametro, unidad, unaCopia(UUID.randomUUID(), false));
            adapter.save(reporte);
            String primero = jdbcTemplate.queryForObject(
                    "SELECT t_contenido::text FROM reporte_servicio WHERE k_id_reporte_servicio = ?", String.class,
                    reporte.getId());

            adapter.save(adapter.findById(reporte.getId()).orElseThrow());

            assertThat(jdbcTemplate.queryForObject(
                            "SELECT t_contenido::text FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            String.class, reporte.getId()))
                    .isEqualTo(primero);
        }

        @Test
        @DisplayName("un contenido version 1 sigue leyendose, sin calibracion, y no se reescribe al leer")
        void leeLaVersionUno() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.fill(null, null, "Hecho", null, null);
            adapter.save(reporte);
            jdbcTemplate.update("UPDATE reporte_servicio SET t_contenido = jsonb_set(t_contenido - 'calibracion',"
                    + " '{version}', '1') WHERE k_id_reporte_servicio = ?", reporte.getId());

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getProcedimientos()).isEqualTo("Hecho");
            assertThat(recuperado.getCalibracion()).isNull();
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT t_contenido ->> 'version' FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            String.class, reporte.getId()))
                    .isEqualTo("1");

            adapter.save(recuperado);
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT t_contenido ->> 'version' FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            String.class, reporte.getId()))
                    .describedAs("se escribe como 2 la proxima vez que se guarda")
                    .isEqualTo("2");
        }

        @Test
        @DisplayName("una version que este codigo no conoce no se interpreta a ciegas")
        void rechazaLaVersionTres() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            adapter.save(reporte);
            jdbcTemplate.update("UPDATE reporte_servicio SET t_contenido = jsonb_set(t_contenido, '{version}', '3')"
                    + " WHERE k_id_reporte_servicio = ?", reporte.getId());

            assertThatThrownBy(() -> adapter.findById(reporte.getId()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("version 3");
        }

        @Test
        @DisplayName("un parametro con la resolucion y sin lecturas vuelve igual: vaciar la tabla se guarda (2026-12-11)")
        void soloLaResolucion() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = unaCalibracion(alcance);
            reporte.recordCalibration(parametro, unidad, new java.math.BigDecimal("0.05"), List.of());
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            var guardado = recuperado.getCalibracion().parametro(parametro).orElseThrow();
            assertThat(guardado.puntos()).isEmpty();
            assertThat(guardado.resolucion()).isEqualByComparingTo("0.05");
            assertThat(guardado.patron(patron)).isPresent();
            assertThat(recuperado.getCalibracion().diceLoMismoQue(reporte.getCalibracion())).isTrue();
        }

        @Test
        @DisplayName("la seccion vacia, solo con el modo calibracion, tambien se conserva")
        void seccionVacia() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.useCalibrationStandard(parametro, unidad, unaCopia(patron, false));
            reporte.removeCalibrationStandard(parametro, patron);
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.esDeCalibracion()).isTrue();
            assertThat(recuperado.getCalibracion().parametros()).isEmpty();
        }

        private ServiceReport cerrable(Alcance alcance) {
            ServiceReport reporte = ServiceReport.open(alcance.orden(), alcance.equipo());
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.fill(null, null, "Calibrado", null, ServiceResult.OPERATIVO);

            return reporte;
        }

        @Test
        @DisplayName("el documento version 3 lleva la plantilla congelada y vuelve igual")
        void laPlantillaCongelada() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = cerrable(alcance);
            var foto = com.malphasos.malphasos.report.application.calibration.UnaFotografia.de(
                    com.malphasos.malphasos.report.application.calibration.UnaPlantilla.completa());
            ReportDocument base = UnDocumento.CUALQUIERA;
            reporte.finish(new ReportDocument(ReportDocument.VERSION, base.orden(), base.cliente(), base.equipo(),
                    base.verificaciones(), base.empresa(), base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(),
                    base.patrones(), foto), LocalDateTime.now());
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getDocumento().calibracion()).isEqualTo(foto);
            assertThat(recuperado.getDocumento().calibracion().parametros().getFirst().pruebas()).hasSize(3);
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT t_documento -> 'calibracion' ->> 'reglaDecision' FROM reporte_servicio"
                                    + " WHERE k_id_reporte_servicio = ?", String.class, reporte.getId()))
                    .isEqualTo("ACEPTACION_SIMPLE");
        }

        @Test
        @DisplayName("un reporte cerrado con su seccion y su plantilla congelada vuelve entero de PostgreSQL, en las dos direcciones de Jackson")
        void cerradoConSeccionYPlantilla() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = unaCalibracion(alcance);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.fill(null, null, "Calibrado", null, ServiceResult.OPERATIVO_CON_RESTRICCIONES);
            // Una plantilla con posiciones y un EMP interpolado, que son lo que mas facil se pierde al serializar.
            var plantilla = com.malphasos.malphasos.report.application.calibration.UnaPlantilla.completa();
            var foto = com.malphasos.malphasos.report.application.calibration.UnaFotografia.de(plantilla);
            ReportDocument base = UnDocumento.CUALQUIERA;
            reporte.finish(new ReportDocument(ReportDocument.VERSION, base.orden(), base.cliente(), base.equipo(),
                    base.verificaciones(), base.empresa(), base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(),
                    base.patrones(), foto), LocalDateTime.now());
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getEstado()).isEqualTo(ReportState.FINALIZADO);
            assertThat(recuperado.getFinalizado()).isNotNull();
            assertThat(recuperado.getCalibracion()).isEqualTo(reporte.getCalibracion());
            assertThat(recuperado.getDocumento().calibracion()).isEqualTo(foto);
            assertThat(recuperado.getDocumento().calibracion().parametros().getFirst().pruebas().stream()
                    .flatMap(prueba -> prueba.puntos().stream()).count()).isEqualTo(5);
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT jsonb_array_length(t_documento -> 'calibracion' -> 'parametros') FROM reporte_servicio"
                                    + " WHERE k_id_reporte_servicio = ?", Integer.class, reporte.getId()))
                    .isEqualTo(1);
            // Y guardarlo otra vez, ya leido, deja el mismo documento: la serializacion es estable en los dos sentidos.
            String primero = jdbcTemplate.queryForObject("SELECT t_documento::text FROM reporte_servicio"
                    + " WHERE k_id_reporte_servicio = ?", String.class, reporte.getId());
            adapter.save(recuperado);
            assertThat(jdbcTemplate.queryForObject("SELECT t_documento::text FROM reporte_servicio"
                            + " WHERE k_id_reporte_servicio = ?", String.class, reporte.getId())).isEqualTo(primero);
        }

        @Test
        @DisplayName("un cerrado con puntos libres vuelve con el valor nulo en la plantilla congelada (version 3) y,"
                + " leido de ella, calcula lo mismo contra la lectura del patron (V71), tambien la unica que guardo en la"
                + " repetibilidad antes del patron en cada toma")
        void cerradoConPuntosLibres() {
            Alcance alcance = unAlcance();
            var plantilla = com.malphasos.malphasos.report.application.calibration.UnaPlantilla.conPuntosLibres();
            var foto = com.malphasos.malphasos.report.application.calibration.UnaFotografia.de(plantilla);
            UUID idParametro = plantilla.getParametros().getFirst().id();
            UUID x1 = com.malphasos.malphasos.report.application.calibration.UnaPlantilla.punto(plantilla, 0,
                    com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape.EXACTITUD, 0).id();
            UUID nominal = com.malphasos.malphasos.report.application.calibration.UnaPlantilla.punto(plantilla, 0,
                    com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape.EXACTITUD, 1).id();
            UUID r1 = com.malphasos.malphasos.report.application.calibration.UnaPlantilla.punto(plantilla, 0,
                    com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape.REPETIBILIDAD, 0).id();
            UUID enUnidad = com.malphasos.malphasos.report.application.calibration.UnaPlantilla.UNIDAD;
            ServiceReport reporte = cerrable(alcance);
            reporte.recordConditions(new com.malphasos.malphasos.report.domain.serviceReport.calibration
                    .AmbientConditions(new java.math.BigDecimal("20"), new java.math.BigDecimal("20.5"),
                            new java.math.BigDecimal("55"), new java.math.BigDecimal("56"), null));
            var copia = unaCopia(patron, false);
            reporte.useCalibrationStandard(idParametro, enUnidad,
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy(
                            copia.id(), enUnidad, false, copia.copiado(), copia.nombre(), copia.marca(), copia.serie(),
                            copia.certificado(), copia.vencimiento(), copia.modelo(), copia.codigoInterno(),
                            copia.rango(), copia.resolucion(), copia.fechaCalibracion(), copia.empresaCalibradora(),
                            copia.incertidumbre(), copia.factorCobertura()));
            reporte.recordCalibration(idParametro, enUnidad, new java.math.BigDecimal("0.1"), List.of(
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(x1,
                            new java.math.BigDecimal("4.2"), List.of(lectura(1, "4.6"))),
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(nominal, null,
                            List.of(lectura(1, "37.1"))),
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(r1,
                            new java.math.BigDecimal("19.4"),
                            List.of(lectura(1, "20.4"), lectura(2, "20.4"), lectura(3, "20.4")))));
            ReportDocument base = UnDocumento.CUALQUIERA;
            // Un documento de la version 3, sin resultados congelados: los de antes de la version 4, que se recalculan.
            reporte.finish(new ReportDocument(3, base.orden(), base.cliente(), base.equipo(),
                    base.verificaciones(), base.empresa(), base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(),
                    base.patrones(), foto), LocalDateTime.now());
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getDocumento().calibracion()).isEqualTo(foto);
            // El contenido escribe los puntos por su identificador como texto: se compara lo que dicen, no su orden.
            assertThat(recuperado.getCalibracion().diceLoMismoQue(reporte.getCalibracion())).isTrue();
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT t_documento ->> 'version' FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            String.class, reporte.getId()))
                    .isEqualTo("3");
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT jsonb_typeof(t_documento -> 'calibracion' -> 'parametros' -> 0 -> 'pruebas' -> 0"
                                    + " -> 'puntos' -> 0 -> 'valor') FROM reporte_servicio WHERE k_id_reporte_servicio = ?",
                            String.class, reporte.getId()))
                    .describedAs("el punto libre se congela con el valor nulo")
                    .isEqualTo("null");

            // Un cerrado de la version 3 se recalcula como lo hace CalibrationSource: con la regla de antes del patron
            // en cada toma, que lee la lectura unica de la repetibilidad como se firmo.
            var desdeLaBase = com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluator
                    .evaluateClosedVersion3(recuperado.getDocumento().calibracion(), recuperado.getCalibracion(),
                            recuperado.getFinalizado().toLocalDate(), recuperado.getResultado());
            var antesDeGuardar = com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluator
                    .evaluateClosedVersion3(foto, reporte.getCalibracion(),
                            reporte.getFinalizado().toLocalDate(), reporte.getResultado());
            assertThat(desdeLaBase).isEqualTo(antesDeGuardar);
            assertThat(desdeLaBase.faltantes()).isEmpty();
            var puntos = desdeLaBase.parametros().getFirst().pruebas().stream()
                    .flatMap(prueba -> prueba.puntos().stream()).toList();
            assertThat(puntos).hasSize(3);
            assertThat(puntos.get(0).valor()).isNull();
            assertThat(puntos.get(0).referencia()).isEqualByComparingTo("4.2");
            assertThat(puntos.get(0).resultado().error()).isEqualByComparingTo("0.4");
            assertThat(puntos.get(1).referencia()).isEqualByComparingTo("37");
            assertThat(puntos.get(2).referencia()).isEqualByComparingTo("19.4");
            assertThat(puntos.get(2).resultado().error()).isEqualByComparingTo("1.0");
            assertThat(puntos.get(2).resultado().conforme()).isTrue();
        }

        private com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading lectura(
                int secuencia, String valor) {
            return new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading(
                    secuencia, new java.math.BigDecimal(valor));
        }

        /**
         * Una calibración de la plantilla completa, cerrada con lo que calculó ese día congelado (versión 4) y con el
         * rango del modelo en el equipo.
         */
        private ServiceReport cerradaConResultados(Alcance alcance) {
            var plantilla = com.malphasos.malphasos.report.application.calibration.UnaPlantilla.completa();
            var foto = com.malphasos.malphasos.report.application.calibration.UnaFotografia.de(plantilla);
            UUID idParametro = plantilla.getParametros().getFirst().id();
            UUID enUnidad = com.malphasos.malphasos.report.application.calibration.UnaPlantilla.UNIDAD;
            ServiceReport reporte = cerrable(alcance);
            reporte.recordConditions(new com.malphasos.malphasos.report.domain.serviceReport.calibration
                    .AmbientConditions(new java.math.BigDecimal("20"), new java.math.BigDecimal("20.5"),
                            new java.math.BigDecimal("55"), new java.math.BigDecimal("56"), null));
            var copia = unaCopia(patron, false);
            reporte.useCalibrationStandard(idParametro, enUnidad,
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy(
                            copia.id(), enUnidad, false, copia.copiado(), copia.nombre(), copia.marca(), copia.serie(),
                            copia.certificado(), copia.vencimiento(), copia.modelo(), copia.codigoInterno(),
                            copia.rango(), copia.resolucion(), copia.fechaCalibracion(), copia.empresaCalibradora(),
                            copia.incertidumbre(), copia.factorCobertura()));
            java.util.function.BiFunction<com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape,
                    Integer, UUID> punto = (forma, posicion) -> com.malphasos.malphasos.report.application.calibration
                            .UnaPlantilla.punto(plantilla, 0, forma, posicion).id();
            var exactitud = com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape.EXACTITUD;
            var posiciones = com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape.POSICIONES;
            var repetibilidad =
                    com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape.REPETIBILIDAD;
            reporte.recordCalibration(idParametro, enUnidad, new java.math.BigDecimal("0.1"), List.of(
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(
                            punto.apply(exactitud, 0), null, List.of(lectura(1, "20.1"))),
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(
                            punto.apply(exactitud, 1), null, List.of(lectura(1, "37.2"))),
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(
                            punto.apply(posiciones, 0), null, List.of(lectura(1, "100.1"))),
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(
                            punto.apply(posiciones, 1), null, List.of(lectura(1, "100.0"))),
                    new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(
                            punto.apply(repetibilidad, 0), null,
                            List.of(lectura(1, "37.0"), lectura(2, "37.1"), lectura(3, "37.2")))));
            ReportDocument base = UnDocumento.CUALQUIERA;
            ReportDocument.Equipo e = base.equipo();
            ReportDocument documento = new ReportDocument(ReportDocument.VERSION, base.orden(), base.cliente(),
                    new ReportDocument.Equipo(e.tipo(), e.marca(), e.modelo(), e.serie(), e.numeroHojaVida(),
                            e.numeroInventario(), e.codigoInterno(), e.tecnologia(), e.uso(), e.riesgo(),
                            e.alimentacion(), e.voltaje(), e.potencia(), e.amperaje(), e.frecuencia(), "0 a 200 kg"),
                    base.verificaciones(), base.empresa(), base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(),
                    base.patrones(), foto);
            LocalDateTime cierre = LocalDateTime.of(2026, 12, 11, 10, 0);
            reporte.finish(UnDocumento.congeladoAlCerrar(documento, reporte, cierre.toLocalDate()), cierre);

            return reporte;
        }

        private String delDocumento(String camino, UUID id) {
            return jdbcTemplate.queryForObject("SELECT t_documento #>> '{" + camino + "}' FROM reporte_servicio"
                    + " WHERE k_id_reporte_servicio = ?", String.class, id);
        }

        private String tipoEnElDocumento(String camino, UUID id) {
            return jdbcTemplate.queryForObject("SELECT jsonb_typeof(t_documento #> '{" + camino + "}') FROM"
                    + " reporte_servicio WHERE k_id_reporte_servicio = ?", String.class, id);
        }

        @Test
        @DisplayName("el documento version 4 lleva los resultados congelados y el rango del modelo, y vuelve igual;"
                + " los numeros, como texto con sus ceros (2026-12-11)")
        void losResultadosCongelados() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = cerradaConResultados(alcance);
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getDocumento()).isEqualTo(reporte.getDocumento());
            assertThat(recuperado.getDocumento().resultadosCalibracion()).isNotNull()
                    .isEqualTo(reporte.getDocumento().resultadosCalibracion());
            assertThat(recuperado.getDocumento().equipo().rango()).isEqualTo("0 a 200 kg");
            assertThat(delDocumento("version", reporte.getId())).isEqualTo("4");
            String primerPunto = "resultadosCalibracion,parametros,0,pruebas,0,puntos,0";
            // Un numero JSON perderia el cero de 0.10 y de 20.10: van como texto, y PostgreSQL no los toca.
            assertThat(tipoEnElDocumento(primerPunto + ",resultado,impreso,error", reporte.getId())).isEqualTo("string");
            assertThat(delDocumento(primerPunto + ",resultado,impreso,error", reporte.getId())).isEqualTo("0.10");
            assertThat(delDocumento(primerPunto + ",resultado,impreso,media", reporte.getId())).isEqualTo("20.10");
            assertThat(delDocumento(primerPunto + ",resultado,impreso,uExpandida", reporte.getId())).isEqualTo("0.31");
            assertThat(tipoEnElDocumento(primerPunto + ",resultado,uCombinada", reporte.getId())).isEqualTo("string");
            assertThat(tipoEnElDocumento(primerPunto + ",resultado,impreso,desviacion", reporte.getId()))
                    .isEqualTo("null");
            // Y guardarlo otra vez, ya leido —la firma de quien recibe llega despues del cierre—, deja el mismo documento.
            String primero = jdbcTemplate.queryForObject("SELECT t_documento::text FROM reporte_servicio"
                    + " WHERE k_id_reporte_servicio = ?", String.class, reporte.getId());
            adapter.save(recuperado);
            assertThat(jdbcTemplate.queryForObject("SELECT t_documento::text FROM reporte_servicio"
                    + " WHERE k_id_reporte_servicio = ?", String.class, reporte.getId())).isEqualTo(primero);
        }

        @Test
        @DisplayName("un documento de la version 3, sin resultados ni rango, se sigue leyendo, y lo cerrado se recalcula"
                + " igual que lo congelado")
        void unDocumentoDeLaVersionTres() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = cerradaConResultados(alcance);
            adapter.save(reporte);
            var congelada = com.malphasos.malphasos.report.application.services.serviceReport.calibration
                    .CalibrationSource.of(adapter.findById(reporte.getId()).orElseThrow(),
                            () -> { throw new AssertionError("un cerrado no lee la plantilla de hoy"); },
                            plantilla -> java.util.Map.of(), java.time.LocalDate.of(2027, 1, 1));
            jdbcTemplate.update("UPDATE reporte_servicio SET t_documento = jsonb_set(t_documento"
                    + " - 'resultadosCalibracion' #- '{equipo,rango}', '{version}', '3')"
                    + " WHERE k_id_reporte_servicio = ?", reporte.getId());

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();
            var recalculada = com.malphasos.malphasos.report.application.services.serviceReport.calibration
                    .CalibrationSource.of(recuperado,
                            () -> { throw new AssertionError("un cerrado no lee la plantilla de hoy"); },
                            plantilla -> java.util.Map.of(), java.time.LocalDate.of(2027, 1, 1));

            assertThat(recuperado.getDocumento().version()).isEqualTo(3);
            assertThat(recuperado.getDocumento().resultadosCalibracion()).isNull();
            assertThat(recuperado.getDocumento().equipo().rango()).isNull();
            assertThat(recalculada.congelado()).isTrue();
            assertThat(recalculada.evaluacion()).usingRecursiveComparison()
                    .withComparatorForType(java.math.BigDecimal::compareTo, java.math.BigDecimal.class)
                    .isEqualTo(congelada.evaluacion());
        }

        @Test
        @DisplayName("un informe que no calibra se guarda sin resultados de calibracion")
        void sinCalibracionSinResultados() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = cerrable(alcance);
            reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.now());
            adapter.save(reporte);

            assertThat(adapter.findById(reporte.getId()).orElseThrow().getDocumento().resultadosCalibracion()).isNull();
            assertThat(tipoEnElDocumento("resultadosCalibracion", reporte.getId())).isEqualTo("null");
        }

        @Test
        @DisplayName("uno cerrado fuera de servicio sin seccion, con la plantilla congelada, tambien vuelve con ella")
        void cerradoSinSeccionConPlantilla() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = cerrable(alcance);
            reporte.fill(null, null, "No enciende", null, ServiceResult.FUERA_DE_SERVICIO);
            var foto = com.malphasos.malphasos.report.application.calibration.UnaFotografia.de(
                    com.malphasos.malphasos.report.application.calibration.UnaPlantilla.completa());
            ReportDocument base = UnDocumento.CUALQUIERA;
            reporte.finish(new ReportDocument(ReportDocument.VERSION, base.orden(), base.cliente(), base.equipo(),
                    base.verificaciones(), base.empresa(), base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(),
                    base.patrones(), foto), LocalDateTime.now());
            adapter.save(reporte);

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.esDeCalibracion()).isFalse();
            assertThat(recuperado.getDocumento().calibracion()).isEqualTo(foto);
        }

        @Test
        @DisplayName("un documento sin la clave de calibracion, el de las versiones 1 y 2, vuelve sin ella")
        void unDocumentoViejo() {
            Alcance alcance = unAlcance();
            ServiceReport reporte = cerrable(alcance);
            reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.now());
            adapter.save(reporte);
            jdbcTemplate.update("UPDATE reporte_servicio SET t_documento = t_documento - 'calibracion'"
                    + " WHERE k_id_reporte_servicio = ?", reporte.getId());

            ServiceReport recuperado = adapter.findById(reporte.getId()).orElseThrow();

            assertThat(recuperado.getDocumento().calibracion()).isNull();
            assertThat(recuperado.getDocumento().orden()).isEqualTo(UnDocumento.CUALQUIERA.orden());
        }
    }
}

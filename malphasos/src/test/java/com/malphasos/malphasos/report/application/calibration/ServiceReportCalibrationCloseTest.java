package com.malphasos.malphasos.report.application.calibration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentTypeServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ModelServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.equipment.domain.equipment.Equipment;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.model.Model;
import com.malphasos.malphasos.equipment.domain.model.TechnicalSheet;
import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.application.ports.output.ServiceReportPersistencePort;
import com.malphasos.malphasos.report.application.services.serviceReport.ReportDocumentComposer;
import com.malphasos.malphasos.report.application.services.serviceReport.ServiceReportService;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationEligibility;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSource;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSnapshots;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.FinishServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordVerificationCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.VerificationReadingCommand;
import com.malphasos.malphasos.report.domain.exception.CalibrationNotApplicableException;
import com.malphasos.malphasos.equipment.domain.equipmentType.TypeVerification;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationMode;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationPoint;
import com.malphasos.malphasos.equipment.domain.magnitude.Magnitude;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeCheck;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeState;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationResults;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.shared.application.ports.output.DocumentImageStorePort;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.shared.domain.image.DocumentImage;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderServicePort;
import com.malphasos.malphasos.workorder.domain.workOrder.ExecutionState;
import com.malphasos.malphasos.workorder.domain.workOrder.Periodicity;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Spy;
import java.time.Clock;
import java.time.ZoneId;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RemoveReferenceStandardCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.UseReferenceStandardCommand;
import java.time.Instant;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Cerrar un reporte de calibración: completo o fuera de servicio, y un punto fuera del EMP no deja el equipo
 * operativo (lote 2, 2026-12-10). Cada guarda se prueba estubando el camino por el que la rechazaría su
 * ausencia, que aquí es cerrar de verdad.
 */
@ExtendWith(MockitoExtension.class)
class ServiceReportCalibrationCloseTest {

    private static final UUID ORDEN = UUID.randomUUID();
    private static final UUID EQUIPO = UUID.randomUUID();
    private static final UUID MODELO = UUID.randomUUID();
    private static final UUID EQUIPO_CATALOGO = UUID.randomUUID();
    private static final UUID PATRON = UUID.randomUUID();
    private static final DocumentImage LOGO = new DocumentImage(new byte[] {1, 2, 3}, "image/png");
    private static final DocumentImage FIRMA = new DocumentImage(new byte[] {4, 5, 6}, "image/png");

    @Mock ServiceReportPersistencePort serviceReportPersistencePort;
    @Mock WorkOrderServicePort workOrderServicePort;
    @Mock ClientEquipmentServicePort clientEquipmentServicePort;
    @Mock ModelServicePort modelServicePort;
    @Mock EquipmentServicePort equipmentServicePort;
    @Mock EquipmentTypeServicePort equipmentTypeServicePort;
    @Mock CalibrationTemplateServicePort calibrationTemplateServicePort;
    @Mock ReportDocumentComposer reportDocumentComposer;
    @Mock EventDispatcherPort eventDispatcherPort;
    @Mock DocumentImageStorePort documentImageStorePort;

    /** El reloj de la aplicacion: Bogota, como en produccion. */
    @Spy Clock reloj = Clock.system(ZoneId.of("America/Bogota"));

    @InjectMocks ServiceReportService service;

    private final CalibrationSnapshots fotografiador = UnaFotografia.fotografiador();
    private CalibrationTemplate plantilla;
    private UUID parametro;

    private static WorkOrder unaOrden(ServiceType servicio) {
        return WorkOrder.rehydrate(ORDEN, UUID.randomUUID(), UUID.randomUUID(), LocalDate.now(), Periodicity.ANUAL,
                servicio, ExecutionState.EN_EJECUCION, UUID.randomUUID(), true);
    }

    private static CalibrationStandardCopy patron(LocalDate vencimiento) {
        return new CalibrationStandardCopy(PATRON, UnaPlantilla.UNIDAD, false, LocalDate.now(), "Termometro patron", "Fluke", "S-1",
                "CAL-9", vencimiento, null, "TP-01", null, "0.01", null, null, new BigDecimal("0.3"),
                new BigDecimal("2"));
    }

    @BeforeEach
    void elEntorno() {
        plantilla = UnaPlantilla.completa();
        parametro = plantilla.getParametros().getFirst().id();
        lenient().when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                .thenReturn(unaOrden(ServiceType.CALIBRACION));
        lenient().when(clientEquipmentServicePort.findById(EQUIPO, ReadScope.unrestricted())).thenReturn(
                ClientEquipment.rehydrate(EQUIPO, "SN-1", MODELO, UUID.randomUUID(), null, null, null, null, null, true));
        lenient().when(modelServicePort.findById(MODELO)).thenReturn(
                Model.rehydrate(MODELO, "Modelo", null, UUID.randomUUID(), EQUIPO_CATALOGO, TechnicalSheet.EMPTY, true));
        lenient().when(equipmentServicePort.findById(EQUIPO_CATALOGO)).thenReturn(
                Equipment.rehydrate(EQUIPO_CATALOGO, UnaPlantilla.TIPO, UUID.randomUUID(), true));
        lenient().when(equipmentTypeServicePort.findById(UnaPlantilla.TIPO)).thenReturn(EquipmentType.rehydrate(
                UnaPlantilla.TIPO, "Termometro", "Definicion", "Cuidados", "Electronica", null, null, List.of(), true));
        lenient().when(calibrationTemplateServicePort.templateOf(UnaPlantilla.TIPO)).thenAnswer(i -> plantilla);
        lenient().when(serviceReportPersistencePort.save(any(ServiceReport.class)))
                .thenAnswer(i -> i.getArgument(0));
        // Cerrar congela el informe: el compositor devuelve el documento con la plantilla fotografiada si el reporte
        // es de calibracion, por la misma regla que el de verdad. Desde el 2026-12-11 el cierre comprueba lo completo
        // sobre esa fotografia y no sobre una suya, de modo que el doble tiene que decidirlo como el real: con la
        // seccion o, sin ella, en una orden de calibracion con plantilla declarada.
        lenient().when(reportDocumentComposer.compose(any(), any())).thenAnswer(llamada ->
                compuesto(llamada.getArgument(0), plantilla));
    }

    /** El documento que compondria el compositor de verdad, fotografiando esa plantilla si el reporte calibra. */
    private ReportDocumentComposer.Composed compuesto(ServiceReport aCerrar, CalibrationTemplate fotografiada) {
        return compuesto(aCerrar, fotografiada, null, null);
    }

    /** El mismo, con el logo de la empresa y la firma del ingeniero que el informe llevaria. */
    private ReportDocumentComposer.Composed compuesto(ServiceReport aCerrar, CalibrationTemplate fotografiada,
            DocumentImage logo, DocumentImage firma) {
        ReportDocument base = UnDocumento.CUALQUIERA;
        CalibrationSnapshot foto = CalibrationEligibility.templateFor(aCerrar,
                        () -> workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()).getTipoServicio(),
                        () -> fotografiada)
                .map(fotografiador::of)
                .orElse(null);

        return new ReportDocumentComposer.Composed(new ReportDocument(base.version(), base.orden(), base.cliente(),
                base.equipo(), base.verificaciones(), base.empresa(), base.ingeniero(), base.huellaFirmaIngeniero(),
                base.pasos(), base.patrones(), foto), logo, firma);
    }

    private PointRecord lecturas(CalibrationShape forma, int posicion, String... valores) {
        List<PointReading> lecturas = new ArrayList<>();
        for (int i = 0; i < valores.length; i++) {
            lecturas.add(new PointReading(i + 1, new BigDecimal(valores[i])));
        }

        return new PointRecord(UnaPlantilla.punto(plantilla, 0, forma, posicion).id(), null, lecturas);
    }

    /** Un reporte con todo lo necesario para cerrar, y el exactitud del primer punto leyendo lo que se pide. */
    private ServiceReport listo(String primeraLectura, ServiceResult resultado, LocalDate vencimientoDelPatron) {
        ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
        reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null), new IntakeCheck(IntakeState.CONFORME, null),
                List.of());
        reporte.recordConditions(new AmbientConditions(
                new BigDecimal("20"), new BigDecimal("20.5"), new BigDecimal("55"), new BigDecimal("56"), null));
        reporte.useCalibrationStandard(parametro, UnaPlantilla.UNIDAD, patron(vencimientoDelPatron));
        reporte.recordCalibration(parametro, UnaPlantilla.UNIDAD, new BigDecimal("0.1"), List.of(
                lecturas(CalibrationShape.EXACTITUD, 0, primeraLectura),
                lecturas(CalibrationShape.EXACTITUD, 1, "37.2"),
                lecturas(CalibrationShape.POSICIONES, 0, "100.1"),
                lecturas(CalibrationShape.POSICIONES, 1, "100.0"),
                lecturas(CalibrationShape.REPETIBILIDAD, 0, "37.0", "37.1", "37.2")));
        reporte.fill(null, null, "Calibracion contra patron", null, resultado);
        reporte.pullEvents();
        guardado(reporte);

        return reporte;
    }

    private void guardado(ServiceReport reporte) {
        lenient().when(serviceReportPersistencePort.findById(reporte.getId())).thenReturn(Optional.of(reporte));
    }

    private void cerrar(ServiceReport reporte) {
        service.finish(new FinishServiceReportCommand(reporte.getId()));
    }

    @Nested
    @DisplayName("Una calibracion completa")
    class Completa {

        @Test
        @DisplayName("se cierra y congela la plantilla del dia en el documento, version 4")
        void cierraYCongela() {
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
            assertThat(reporte.getDocumento().calibracion()).isNotNull();
            assertThat(reporte.getDocumento().calibracion().parametros()).hasSize(1);
            assertThat(reporte.getDocumento().calibracion().reglaDecision()).isEqualTo("ACEPTACION_SIMPLE");
            assertThat(reporte.getDocumento().calibracion().calculo()).isEqualTo("GUM-1");
            assertThat(ReportDocument.VERSION).isEqualTo(4);
            verify(serviceReportPersistencePort).save(reporte);
        }

        @Test
        @DisplayName("congela lo que la calibracion calculo ese dia, con su texto impreso: el informe firmado no se"
                + " recalcula (2026-12-11)")
        void congelaLosResultados() {
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));

            cerrar(reporte);

            CalibrationResults resultados = reporte.getDocumento().resultadosCalibracion();
            assertThat(reporte.getDocumento().version()).isEqualTo(4);
            assertThat(resultados).isNotNull();
            assertThat(resultados.faltantes()).isEmpty();
            assertThat(resultados.puntosCompletos()).isEqualTo(5);
            assertThat(resultados.hayNoConforme()).isFalse();
            assertThat(resultados.parametros().getFirst().idPatron()).isEqualTo(PATRON);
            // Patron de U = 0,3 con k = 2 y resolucion 0,1: con una lectura U = 0,3055… → 0,31; la repetibilidad
            // de 37,0 37,1 37,2 suma s/√3 y da U = 0,3266… → 0,33, con s = 0,10.
            assertThat(resultados.parametros().getFirst().pruebas().stream()
                    .flatMap(prueba -> prueba.puntos().stream())
                    .map(punto -> punto.resultado().impreso())
                    .map(i -> i.media() + " " + i.error() + " " + i.desviacion() + " " + i.uExpandida()))
                    .containsExactly(
                            "20.10 0.10 null 0.31",
                            "37.20 0.20 null 0.31",
                            "100.10 0.10 null 0.31",
                            "100.00 0.00 null 0.31",
                            "37.10 0.10 0.10 0.33");
        }

        @Test
        @DisplayName("cerrar congela la familia de la calibracion, y cambiarla despues no cambia el informe cerrado"
                + " (lote B)")
        void congelaLaFamilia() {
            plantilla = UnaPlantilla.enFamilia(plantilla, CalibrationFamily.BALANZAS);
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));

            cerrar(reporte);

            assertThat(reporte.getDocumento().calibracion().familia()).isEqualTo("BALANZAS");
            // La calibracion del tipo pasa a otra familia: el informe ya firmado sigue diciendo la suya.
            plantilla = UnaPlantilla.enFamilia(plantilla, CalibrationFamily.TERMOMETRIA);
            CalibrationSource.Outcome impreso = CalibrationSource.of(reporte, () -> fotografiador.of(plantilla),
                    foto -> Map.of(), LocalDate.now());
            assertThat(impreso.congelado()).isTrue();
            assertThat(impreso.plantilla().familia()).isEqualTo("BALANZAS");
            assertThat(impreso.plantilla().esDeBalanzas()).isTrue();
        }

        @Test
        @DisplayName("un borrador usa la familia de la calibracion de hoy (lote B)")
        void unBorradorLaDeHoy() {
            plantilla = UnaPlantilla.enFamilia(plantilla, CalibrationFamily.TERMOMETRIA);
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));
            plantilla = UnaPlantilla.enFamilia(plantilla, CalibrationFamily.BALANZAS);

            CalibrationSource.Outcome vivo = CalibrationSource.of(reporte, () -> fotografiador.of(plantilla),
                    foto -> Map.of(), LocalDate.now());

            assertThat(vivo.congelado()).isFalse();
            assertThat(vivo.plantilla().familia()).isEqualTo("BALANZAS");
        }

        @Test
        @DisplayName("un reporte que no calibra se cierra sin resultados de calibracion")
        void sinCalibracionNoCongelaResultados() {
            plantilla = UnaPlantilla.vacia();
            ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null), new IntakeCheck(IntakeState.CONFORME, null),
                    List.of());
            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            reporte.pullEvents();
            guardado(reporte);

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
            assertThat(reporte.getDocumento().calibracion()).isNull();
            assertThat(reporte.getDocumento().resultadosCalibracion()).isNull();
        }

        @Test
        @DisplayName("el ultimo dia de vigencia del patron todavia vale")
        void elUltimoDia() {
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now());

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
        }

        @Test
        @DisplayName("un patron con el certificado vencido, copiado como estaba, impide cerrar")
        void patronVencido() {
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().minusDays(1));

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte)).withMessageContaining("venció");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("un parametro que la plantilla ya no tiene no impide cerrar con su patron vencido")
        void huerfanoVencidoNoImpide() {
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));
            UUID huerfano = UUID.randomUUID();
            CalibrationStandardCopy vencido = patron(LocalDate.now().minusYears(1));
            reporte.useCalibrationStandard(huerfano, UnaPlantilla.UNIDAD, new CalibrationStandardCopy(UUID.randomUUID(),
                    UnaPlantilla.UNIDAD, false, vencido.copiado(), "Patron viejo", null, "S-9", "CAL-1",
                    vencido.vencimiento(), null, null, null, null, null, null, new BigDecimal("0.3"),
                    new BigDecimal("2")));

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
            assertThat(reporte.getCalibracion().parametro(huerfano)).isPresent();
        }

        @Test
        @DisplayName("el dia del cierre es el del reloj de la aplicacion: a las diez de la noche en Bogota todavia es hoy")
        void elDiaEsElDeLaZonaDeLaEmpresa() {
            // 2026-01-02 03:00 UTC es el 1 de enero a las 22:00 en Bogota: el certificado que vence el 1 vale todavia.
            ReflectionTestUtils.setField(service, "reloj",
                    Clock.fixed(Instant.parse("2026-01-02T03:00:00Z"), ZoneId.of("America/Bogota")));
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.of(2026, 1, 1));

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
            assertThat(reporte.getFinalizado().toLocalDate()).isEqualTo(LocalDate.of(2026, 1, 1));
        }

        @Test
        @DisplayName("y un dia despues del vencimiento, en esa zona, ya no vale")
        void alDiaSiguienteYaNoVale() {
            ReflectionTestUtils.setField(service, "reloj",
                    Clock.fixed(Instant.parse("2026-01-02T05:30:00Z"), ZoneId.of("America/Bogota")));
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.of(2026, 1, 1));

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte)).withMessageContaining("venció");
        }

        @Test
        @DisplayName("no pide las lecturas de verificacion del tipo aunque el tipo se verifique")
        void noPideVerificacion() {
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));
            com.malphasos.malphasos.equipment.domain.magnitude.Magnitude presion =
                    new com.malphasos.malphasos.equipment.domain.magnitude.Magnitude(UUID.randomUUID(), "presion",
                            "Presion", true);
            com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit mmhg =
                    new com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit(UUID.randomUUID(),
                            presion.id(), "mmHg", "milimetro de mercurio", true);
            when(equipmentTypeServicePort.findById(UnaPlantilla.TIPO)).thenReturn(EquipmentType.rehydrate(
                    UnaPlantilla.TIPO, "Tensiometro", "Definicion", "Cuidados", "Electronica", null, null,
                    List.of(com.malphasos.malphasos.equipment.domain.equipmentType.TypeVerification.of(presion, mmhg,
                            com.malphasos.malphasos.equipment.domain.equipmentType.VerificationMode.PATRON_CONSTANTE,
                            List.of(com.malphasos.malphasos.equipment.domain.equipmentType.VerificationPoint.of(1,
                                    new BigDecimal("50"))))),
                    true));

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
        }
    }

    @Nested
    @DisplayName("Un reporte cerrado antes de que el informe se congelara")
    class CongeladoTarde {

        @Test
        @DisplayName("si calibra, congela lo calculado contra el dia en que se cerro, no contra hoy")
        void contraElDiaDelCierre() {
            // Se cerro el 1 de junio con un certificado vigente hasta el 15: hoy ya vencio.
            CalibrationStandardCopy copia = patron(LocalDate.of(2026, 6, 15));
            ServiceReport cerrado = ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.FINALIZADO,
                    null, null, "Calibrado", null, null, null, List.of(), new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of(), null, ServiceResult.FUERA_DE_SERVICIO,
                    LocalDate.of(2026, 6, 1).atTime(9, 0), List.of(), List.of(), true, null, false, null, null,
                    new CalibrationRecord(new AmbientConditions(new BigDecimal("20"), new BigDecimal("20.5"),
                            new BigDecimal("55"), new BigDecimal("56"), null),
                            List.of(new ParameterRecord(parametro, UnaPlantilla.UNIDAD, null, List.of(copia), List.of()))));
            when(serviceReportPersistencePort.findFinishedWithoutDocument()).thenReturn(List.of(cerrado));

            service.freezeClosedWithoutDocument();

            assertThat(cerrado.isDocumentoTardio()).isTrue();
            assertThat(cerrado.getDocumento().resultadosCalibracion().parametros().getFirst().patrones())
                    .singleElement().satisfies(p -> assertThat(p.vigente()).isTrue());
        }
    }

    @Nested
    @DisplayName("Lo que falta para cerrar")
    class Incompleta {

        private ServiceReport sinCondiciones() {
            ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.fill(null, null, "Calibracion", null, ServiceResult.OPERATIVO);
            reporte.useCalibrationStandard(parametro, UnaPlantilla.UNIDAD, patron(LocalDate.now().plusYears(1)));
            reporte.pullEvents();
            guardado(reporte);

            return reporte;
        }

        @Test
        @DisplayName("las condiciones ambientales: sin las cuatro no se cierra")
        void sinCondicionesNoCierra() {
            ServiceReport reporte = sinCondiciones();

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("temperatura inicial")
                    .withMessageContaining("humedad final");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("la presion es opcional: con las otras cuatro condiciones y todo lo demas, se cierra")
        void presionOpcional() {
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));

            assertThat(reporte.getCalibracion().condiciones().presion()).isNull();
            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
        }

        @Test
        @DisplayName("una lectura menos de las que declara un punto impide cerrar")
        void faltaUnaLectura() {
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));
            reporte.recordCalibration(parametro, UnaPlantilla.UNIDAD, new BigDecimal("0.1"), List.of(
                    lecturas(CalibrationShape.EXACTITUD, 0, "20.1"),
                    lecturas(CalibrationShape.REPETIBILIDAD, 0, "37.0", "37.1")));

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("faltan lecturas");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
        }

        @Test
        @DisplayName("sin patron en un parametro no se cierra: sin el no hay incertidumbre")
        void sinPatron() {
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));
            reporte.removeCalibrationStandard(parametro, PATRON);

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("falta elegir un patrón");
        }

        @Test
        @DisplayName("sin la resolucion del equipo no se cierra")
        void sinResolucion() {
            ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.recordConditions(new AmbientConditions(
                    new BigDecimal("20"), new BigDecimal("20.5"), new BigDecimal("55"), new BigDecimal("56"), null));
            reporte.useCalibrationStandard(parametro, UnaPlantilla.UNIDAD, patron(LocalDate.now().plusYears(1)));
            reporte.fill(null, null, "Calibracion", null, ServiceResult.OPERATIVO);
            guardado(reporte);

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("falta la resolución");
        }

        @Test
        @DisplayName("un reporte de una orden de calibracion sin nada registrado tampoco se cierra como si no hubiera nada")
        void ordenDeCalibracionSinNada() {
            ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.fill(null, null, "Calibracion", null, ServiceResult.OPERATIVO);
            guardado(reporte);

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("No se puede cerrar la calibración");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
        }

        @Test
        @DisplayName("lo completo se comprueba sobre la plantilla que el informe congela, no sobre otra fotografia de la"
                + " de hoy: lo que se comprobo es lo que se congela (2026-12-11)")
        void loComprobadoEsLoCongelado() {
            // Lo medido esta completo contra la plantilla que el catalogo da hoy, y el documento congela otra: la
            // que de verdad se imprimiria. Comprobar contra la primera cerraria un informe con la segunda a medias.
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));
            CalibrationTemplate otra = UnaPlantilla.dosParametros();
            doAnswer(llamada -> compuesto(llamada.getArgument(0), otra))
                    .when(reportDocumentComposer).compose(any(), any());

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageStartingWith("No se puede cerrar la calibración: falta");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
            assertThat(reporte.getDocumento()).isNull();
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("lo que falta se comprueba antes de guardar el logo y la firma que el informe lleva: un cierre"
                + " rechazado no deja imagenes en el almacen")
        void rechazadaNoGuardaImagenes() {
            ServiceReport reporte = sinCondiciones();
            doAnswer(llamada -> compuesto(llamada.getArgument(0), plantilla, LOGO, FIRMA))
                    .when(reportDocumentComposer).compose(any(), any());

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageStartingWith("No se puede cerrar la calibración: falta");
            verify(documentImageStorePort, never()).store(any());
        }

        @Test
        @DisplayName("y una que se cierra guarda los dos: el doble los entrega de verdad")
        void cerradaGuardaImagenes() {
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));
            doAnswer(llamada -> compuesto(llamada.getArgument(0), plantilla, LOGO, FIRMA))
                    .when(reportDocumentComposer).compose(any(), any());

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
            verify(documentImageStorePort).store(LOGO);
            verify(documentImageStorePort).store(FIRMA);
        }

        @Test
        @DisplayName("si la plantilla ya no existe no se cierra: no hay contra que cerrar")
        void plantillaRetirada() {
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));
            plantilla = UnaPlantilla.vacia();

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("ya no tiene plantilla");
        }

        @Test
        @DisplayName("que la plantilla siga declarada se lee del documento que se congela, no de otra lectura del"
                + " catalogo: la misma fotografia que se comprueba completa (2026-12-11)")
        void plantillaRetiradaEnElDocumento() {
            // El catalogo todavia da la plantilla cuando el cierre decide que es una calibracion, y el documento
            // fotografia una ya vaciada: sin parametros, lo calculado no echa nada en falta y se cerraria un informe
            // de calibracion que no calibra nada.
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));
            doAnswer(llamada -> compuesto(llamada.getArgument(0), UnaPlantilla.vacia(), LOGO, FIRMA))
                    .when(reportDocumentComposer).compose(any(), any());

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessage("No se puede cerrar la calibración: el tipo de equipo ya no tiene plantilla de"
                            + " calibración");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
            verify(serviceReportPersistencePort, never()).save(any());
            verify(documentImageStorePort, never()).store(any());
        }

        @Test
        @DisplayName("si la plantilla cambio despues de las lecturas, el parametro hay que volver a enviarlo")
        void obsoleto() {
            // Las lecturas se tomaron con el parametro en otra unidad que la que la plantilla de hoy le da.
            UUID unidadVieja = UUID.randomUUID();
            ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.recordConditions(new AmbientConditions(new BigDecimal("20"), new BigDecimal("20"),
                    new BigDecimal("50"), new BigDecimal("50"), null));
            reporte.useCalibrationStandard(parametro, unidadVieja, patron(LocalDate.now().plusYears(1)));
            reporte.recordCalibration(parametro, unidadVieja, new BigDecimal("0.1"),
                    List.of(lecturas(CalibrationShape.EXACTITUD, 0, "20.1")));
            reporte.fill(null, null, "Calibracion", null, ServiceResult.OPERATIVO);
            guardado(reporte);

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("volver a enviar el parámetro");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
        }
    }

    @Nested
    @DisplayName("Fuera de servicio")
    class FueraDeServicio {

        /** Un equipo que no enciende: las cuatro condiciones, un patron copiado y ninguna lectura ni resolucion. */
        private ServiceReport sinLecturas(boolean conCondiciones, LocalDate vencimientoDelPatron, UUID unidadDelPatron) {
            ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.NO_CONFORME, "No enciende"), List.of());
            if (conCondiciones) {
                reporte.recordConditions(new AmbientConditions(
                        new BigDecimal("20"), new BigDecimal("20.5"), new BigDecimal("55"), new BigDecimal("56"), null));
            }
            if (vencimientoDelPatron != null) {
                CalibrationStandardCopy copia = patron(vencimientoDelPatron);
                reporte.useCalibrationStandard(parametro, unidadDelPatron, new CalibrationStandardCopy(copia.id(),
                        unidadDelPatron, false, copia.copiado(), copia.nombre(), copia.marca(), copia.serie(),
                        copia.certificado(), copia.vencimiento(), copia.modelo(), copia.codigoInterno(), copia.rango(),
                        copia.resolucion(), copia.fechaCalibracion(), copia.empresaCalibradora(), copia.incertidumbre(),
                        copia.factorCobertura()));
            }
            reporte.fill(null, null, "No enciende", null, ServiceResult.FUERA_DE_SERVICIO);
            guardado(reporte);

            return reporte;
        }

        @Test
        @DisplayName("exime de las lecturas y de la resolucion: un equipo que no enciende no se puede medir")
        void eximeDeLasLecturas() {
            ServiceReport reporte = sinLecturas(true, LocalDate.now().plusYears(1), UnaPlantilla.UNIDAD);

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
            assertThat(reporte.getResultado()).isEqualTo(ServiceResult.FUERA_DE_SERVICIO);
            assertThat(reporte.getCalibracion().parametro(parametro).orElseThrow().puntos()).isEmpty();
        }

        @Test
        @DisplayName("no exime de las cuatro condiciones ambientales")
        void noEximeLasCondiciones() {
            ServiceReport reporte = sinLecturas(false, LocalDate.now().plusYears(1), UnaPlantilla.UNIDAD);

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("temperatura inicial")
                    .withMessageContaining("humedad final");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("no exime de elegir un patron en cada parametro")
        void noEximeElPatron() {
            ServiceReport reporte = sinLecturas(true, null, null);

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("falta elegir un patrón");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
        }

        @Test
        @DisplayName("no exime de un certificado vencido en lo que si se eligio")
        void noEximeLaVigencia() {
            ServiceReport reporte = sinLecturas(true, LocalDate.now().minusDays(1), UnaPlantilla.UNIDAD);

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte)).withMessageContaining("venció");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
        }

        @Test
        @DisplayName("no exime de un patron copiado en otra unidad que la del parametro")
        void noEximeLaUnidad() {
            ServiceReport reporte = sinLecturas(true, LocalDate.now().plusYears(1), UUID.randomUUID());

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("otra unidad");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
        }
    }

    @Nested
    @DisplayName("Un punto fuera del error máximo permitido")
    class PuntoFueraDelEmp {

        @Test
        @DisplayName("impide el resultado operativo")
        void impideOperativo() {
            // El EMP del primer punto es 0,5: leer 21,0 donde se esperaba 20 es un error de 1.
            ServiceReport reporte = listo("21.0", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("operativo")
                    .withMessageContaining("error máximo permitido");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("deja cerrar con restricciones: el equipo no es operativo sin mas, pero tampoco esta roto")
        void conRestricciones() {
            ServiceReport reporte =
                    listo("21.0", ServiceResult.OPERATIVO_CON_RESTRICCIONES, LocalDate.now().plusYears(1));

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
        }

        @Test
        @DisplayName("deja cerrar fuera de servicio")
        void fueraDeServicio() {
            ServiceReport reporte = listo("21.0", ServiceResult.FUERA_DE_SERVICIO, LocalDate.now().plusYears(1));

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
        }

        @Test
        @DisplayName("un punto al limite del EMP no lo impide: el limite cuenta como conforme")
        void alLimite() {
            ServiceReport reporte = listo("20.5", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
        }
    }

    @Nested
    @DisplayName("Un reporte que no es de calibracion")
    class NoEsDeCalibracion {

        @Test
        @DisplayName("sigue su flujo de siempre, aunque el tipo tenga plantilla, y no consulta la plantilla")
        void sigueElFlujo() {
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ServiceType.PREVENTIVO));
            ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            guardado(reporte);

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
            assertThat(reporte.getDocumento().calibracion()).isNull();
            verify(calibrationTemplateServicePort, never()).templateOf(any());
        }
    }

    @Nested
    @DisplayName("Un reporte de calibracion no registra lecturas de verificacion")
    class SinVerificacion {

        /** Un borrador de la orden de calibracion de un tipo con plantilla al que nadie le ha escrito nada. */
        private ServiceReport sinEscribir() {
            ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
            reporte.pullEvents();
            guardado(reporte);

            return reporte;
        }

        @Test
        @DisplayName("lo es desde que existe: sin que nadie escriba nada, registrar lecturas de verificacion se rechaza con 409")
        void desdeQueExiste() {
            ServiceReport reporte = sinEscribir();

            assertThatExceptionOfType(CalibrationNotApplicableException.class).isThrownBy(() -> service.recordVerification(
                    new RecordVerificationCommand(reporte.getId(), List.of(new VerificationReadingCommand(
                            UUID.randomUUID(), UUID.randomUUID(), 1, new BigDecimal("50"), new BigDecimal("50.1"))))));
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("elegir un patron de verificacion tambien se rechaza")
        void elegirPatron() {
            ServiceReport reporte = sinEscribir();

            assertThatExceptionOfType(CalibrationNotApplicableException.class).isThrownBy(() ->
                    service.useReferenceStandard(new UseReferenceStandardCommand(
                            reporte.getId(), UUID.randomUUID(), UUID.randomUUID())));
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("y quitarlo")
        void quitarPatron() {
            ServiceReport reporte = sinEscribir();

            assertThatExceptionOfType(CalibrationNotApplicableException.class).isThrownBy(() ->
                    service.removeReferenceStandard(new RemoveReferenceStandardCommand(
                            reporte.getId(), UUID.randomUUID(), UUID.randomUUID())));
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("uno de una orden que no es de calibracion sigue su flujo: el patron de verificacion se quita")
        void ordenPreventiva() {
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ServiceType.PREVENTIVO));
            ServiceReport reporte = sinEscribir();
            UUID verificacion = UUID.randomUUID();
            reporte.useReferenceStandard(verificacion, PATRON);
            reporte.pullEvents();

            service.removeReferenceStandard(new RemoveReferenceStandardCommand(reporte.getId(), verificacion, PATRON));

            assertThat(reporte.patronesActivos()).isEmpty();
        }

        @Test
        @DisplayName("uno que ya tiene lecturas o patrones de verificacion, de antes de la regla, conserva su flujo sin consultar la plantilla")
        void conDatosDeVerificacionSigueSuFlujo() {
            ServiceReport reporte = sinEscribir();
            UUID verificacion = UUID.randomUUID();
            reporte.useReferenceStandard(verificacion, PATRON);
            reporte.pullEvents();

            service.removeReferenceStandard(new RemoveReferenceStandardCommand(reporte.getId(), verificacion, PATRON));

            assertThat(reporte.patronesActivos()).isEmpty();
            verify(calibrationTemplateServicePort, never()).templateOf(any());
        }

        @Test
        @DisplayName("registrar una verificacion en uno con su seccion se rechaza con un conflicto, no se guarda")
        void verificacionEnUnaCalibracion() {
            ServiceReport reporte = listo("20.1", ServiceResult.OPERATIVO, LocalDate.now().plusYears(1));
            Magnitude presion = new Magnitude(UUID.randomUUID(), "presion", "Presion", true);
            MeasurementUnit mmhg = new MeasurementUnit(UUID.randomUUID(), presion.id(), "mmHg", "milimetro", true);
            VerificationPoint punto = VerificationPoint.of(1, new BigDecimal("50"));
            TypeVerification verificacion =
                    TypeVerification.of(presion, mmhg, VerificationMode.PATRON_CONSTANTE, List.of(punto));
            // El tipo se verifica y la lectura es valida contra el: lo unico que la rechaza es la calibracion.
            when(equipmentTypeServicePort.findById(UnaPlantilla.TIPO)).thenReturn(EquipmentType.rehydrate(
                    UnaPlantilla.TIPO, "Tensiometro", "Definicion", "Cuidados", "Electronica", null, null,
                    List.of(verificacion), true));

            assertThatExceptionOfType(CalibrationNotApplicableException.class).isThrownBy(() -> service.recordVerification(
                            new RecordVerificationCommand(reporte.getId(), List.of(new VerificationReadingCommand(
                                    verificacion.id(), punto.id(), 1, new BigDecimal("50"), new BigDecimal("50.1"))))))
                    .withMessageContaining("reporte de calibración");
            assertThat(reporte.lecturasActivas()).isEmpty();
            verify(serviceReportPersistencePort, never()).save(any());
        }
    }

    @Nested
    @DisplayName("Con puntos libres, contra la lectura del patron (V71)")
    class PuntosLibres {

        @BeforeEach
        void unTermohigrometro() {
            plantilla = UnaPlantilla.conPuntosLibres();
            parametro = plantilla.getParametros().getFirst().id();
        }

        private PointRecord en(CalibrationShape forma, int posicion, String patron, String... valores) {
            List<PointReading> lecturas = new ArrayList<>();
            for (int i = 0; i < valores.length; i++) {
                lecturas.add(new PointReading(i + 1, new BigDecimal(valores[i])));
            }

            return new PointRecord(UnaPlantilla.punto(plantilla, 0, forma, posicion).id(),
                    patron == null ? null : new BigDecimal(patron), lecturas);
        }

        /** La repetibilidad con el patrón leído en cada toma, el mismo en todas (2026-12-15). */
        private PointRecord tomas(String patron, String... valores) {
            List<PointReading> lecturas = new ArrayList<>();
            List<PointReading> patrones = new ArrayList<>();
            for (int i = 0; i < valores.length; i++) {
                lecturas.add(new PointReading(i + 1, new BigDecimal(valores[i])));
                patrones.add(new PointReading(i + 1, new BigDecimal(patron)));
            }

            return new PointRecord(UnaPlantilla.punto(plantilla, 0, CalibrationShape.REPETIBILIDAD, 0).id(), null,
                    lecturas, patrones);
        }

        private ServiceReport conLibres(String patronDeX1, String lecturaDeX1, ServiceResult resultado) {
            return conLibres(patronDeX1, lecturaDeX1, resultado, tomas("19.4", "20.4", "20.4", "20.4"));
        }

        private ServiceReport conLibres(String patronDeX1, String lecturaDeX1, ServiceResult resultado,
                PointRecord repetibilidad) {
            ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                    new IntakeCheck(IntakeState.CONFORME, null), List.of());
            reporte.recordConditions(new AmbientConditions(
                    new BigDecimal("20"), new BigDecimal("20.5"), new BigDecimal("55"), new BigDecimal("56"), null));
            reporte.useCalibrationStandard(parametro, UnaPlantilla.UNIDAD, patron(LocalDate.now().plusYears(1)));
            reporte.recordCalibration(parametro, UnaPlantilla.UNIDAD, new BigDecimal("0.1"), List.of(
                    en(CalibrationShape.EXACTITUD, 0, patronDeX1, lecturaDeX1),
                    en(CalibrationShape.EXACTITUD, 1, null, "37.2"),
                    repetibilidad));
            reporte.fill(null, null, "Calibracion por comparacion", null, resultado);
            reporte.pullEvents();
            guardado(reporte);

            return reporte;
        }

        @Test
        @DisplayName("con la lectura del patron en cada punto libre se cierra, y el punto congelado no tiene valor")
        void cierra() {
            ServiceReport reporte = conLibres("4.2", "4.6", ServiceResult.OPERATIVO);

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
            assertThat(reporte.getDocumento().calibracion().parametros().getFirst().pruebas().getFirst().puntos()
                    .getFirst().valor()).isNull();
        }

        @Test
        @DisplayName("sin la lectura del patron de un punto libre no se cierra, y no se guarda")
        void sinLaLecturaDelPatron() {
            ServiceReport reporte = conLibres(null, "4.6", ServiceResult.OPERATIVO);

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("falta la lectura del patrón en 1 punto libre");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("fuera de servicio no la pide: a un equipo que no enciende no se le compara con nada")
        void fueraDeServicio() {
            ServiceReport reporte = conLibres(null, "4.6", ServiceResult.FUERA_DE_SERVICIO);

            cerrar(reporte);

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
        }

        @Test
        @DisplayName("con el patron en cada toma se congela su media, y lo congelado se lee igual")
        void congelaLaMediaDelPatron() {
            ServiceReport reporte = conLibres("4.2", "4.6", ServiceResult.OPERATIVO,
                    tomas("19.4", "20.4", "20.4", "20.4"));

            cerrar(reporte);

            var r1 = reporte.getDocumento().resultadosCalibracion().parametros().getFirst().pruebas().get(1).puntos()
                    .getFirst();
            // Las lecturas se guardan con la escala de la columna; la media de un patrón constante es esa lectura.
            assertThat(r1.referencia()).isEqualTo("19.400000");
            assertThat(r1.resultado().mediaPatron()).isEqualTo("19.400000");
            assertThat(r1.resultado().impreso().mediaPatron()).isEqualTo("19.40");
        }

        @Test
        @DisplayName("un borrador con la lectura unica del patron en la repetibilidad no se cierra: hay que volver a"
                + " enviar el parametro")
        void conLaLecturaUnicaNoSeCierra() {
            ServiceReport reporte = conLibres("4.2", "4.6", ServiceResult.OPERATIVO,
                    en(CalibrationShape.REPETIBILIDAD, 0, "19.4", "20.4", "20.4", "20.4"));

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("cambió la calibración del catálogo o la forma de tomar sus lecturas");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("un punto libre fuera del EMP contra su patron no deja el equipo operativo")
        void fueraDelEmp() {
            // X1: 5,3 contra un patron de 4,2 es un error de 1,1, y su EMP es 1.
            ServiceReport reporte = conLibres("4.2", "5.3", ServiceResult.OPERATIVO);

            assertThatIllegalStateException().isThrownBy(() -> cerrar(reporte))
                    .withMessageContaining("no puede quedar operativo");
        }
    }
}

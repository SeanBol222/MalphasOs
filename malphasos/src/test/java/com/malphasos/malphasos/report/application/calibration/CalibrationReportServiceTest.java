package com.malphasos.malphasos.report.application.calibration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.MetrologyCatalogServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ModelServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.equipment.domain.equipment.Equipment;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.equipment.domain.model.Model;
import com.malphasos.malphasos.equipment.domain.model.TechnicalSheet;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardNotFoundException;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RemoveCalibrationStandardCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.UseCalibrationStandardCommand;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.application.model.CalibrationView;
import com.malphasos.malphasos.report.application.ports.input.ServiceReportServicePort;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSnapshots;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import java.time.LocalDateTime;
import com.malphasos.malphasos.report.application.ports.output.ServiceReportPersistencePort;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationReportService;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordCalibrationConditionsCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordCalibrationParameterCommand;
import com.malphasos.malphasos.report.domain.exception.CalibrationNotApplicableException;
import com.malphasos.malphasos.report.domain.exception.ServiceReportNotFoundException;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationReading;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderServicePort;
import com.malphasos.malphasos.workorder.domain.workOrder.ExecutionState;
import com.malphasos.malphasos.workorder.domain.workOrder.Periodicity;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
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
import java.time.Instant;
import org.springframework.test.util.ReflectionTestUtils;
import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeCheck;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeState;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator.PointResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator.PrintedPoint;
import java.util.ArrayList;
import org.mockito.MockedStatic;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;

/**
 * Las reglas cruzadas de la calibración de un reporte: las que exigen preguntar a la orden o a la plantilla del
 * catálogo y que por eso no caben en el agregado.
 *
 * <p>Toda consulta que una regla atraviesa va estubada, y las guardas se prueban estubando el camino por el que
 * rechazaría su ausencia: es la lección de {@code EquipmentChainServiceTest}.
 */
@ExtendWith(MockitoExtension.class)
class CalibrationReportServiceTest {

    static final UUID ORDEN = UUID.randomUUID();
    static final UUID EQUIPO = UUID.randomUUID();
    static final UUID MODELO = UUID.randomUUID();
    static final UUID EQUIPO_CATALOGO = UUID.randomUUID();

    @Mock ServiceReportPersistencePort serviceReportPersistencePort;
    @Mock WorkOrderServicePort workOrderServicePort;
    @Mock ClientEquipmentServicePort clientEquipmentServicePort;
    @Mock ModelServicePort modelServicePort;
    @Mock EquipmentServicePort equipmentServicePort;
    @Mock CalibrationTemplateServicePort calibrationTemplateServicePort;
    @Mock CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort;
    @Mock ReferenceStandardServicePort referenceStandardServicePort;
    @Mock MetrologyCatalogServicePort metrologyCatalogServicePort;
    @Mock EventDispatcherPort eventDispatcherPort;
    @Mock ServiceReportServicePort serviceReportServicePort;
    @Mock CalibrationSnapshots calibrationSnapshots;

    /** El reloj de la aplicacion: Bogota, como en produccion. */
    @Spy Clock reloj = Clock.system(ZoneId.of("America/Bogota"));

    @InjectMocks CalibrationReportService service;

    static WorkOrder unaOrden(ServiceType servicio, ExecutionState estado, boolean activa) {
        return WorkOrder.rehydrate(ORDEN, UUID.randomUUID(), UUID.randomUUID(), LocalDate.now(), Periodicity.ANUAL,
                servicio, estado, UUID.randomUUID(), activa);
    }

    @BeforeEach
    void laCadenaYLaOrden() {
        lenient().when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                .thenReturn(unaOrden(ServiceType.CALIBRACION, ExecutionState.EN_EJECUCION, true));
        lenient().when(clientEquipmentServicePort.findById(EQUIPO, ReadScope.unrestricted())).thenReturn(
                ClientEquipment.rehydrate(EQUIPO, "SN-1", MODELO, UUID.randomUUID(), null, null, null, null, null, true));
        lenient().when(modelServicePort.findById(MODELO)).thenReturn(
                Model.rehydrate(MODELO, "Modelo", null, UUID.randomUUID(), EQUIPO_CATALOGO, TechnicalSheet.EMPTY, true));
        lenient().when(equipmentServicePort.findById(EQUIPO_CATALOGO)).thenReturn(
                Equipment.rehydrate(EQUIPO_CATALOGO, UnaPlantilla.TIPO, UUID.randomUUID(), true));
        lenient().when(serviceReportPersistencePort.save(any(ServiceReport.class)))
                .thenAnswer(invocacion -> invocacion.getArgument(0));
    }

    /** Un borrador de la orden de calibración, guardado. */
    ServiceReport unBorrador() {
        ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
        reporte.pullEvents();
        lenient().when(serviceReportPersistencePort.findById(reporte.getId())).thenReturn(Optional.of(reporte));

        return reporte;
    }

    void conPlantilla(CalibrationTemplate plantilla) {
        lenient().when(calibrationTemplateServicePort.templateOf(UnaPlantilla.TIPO)).thenReturn(plantilla);
    }

    static RecordCalibrationConditionsCommand condiciones(UUID id) {
        return new RecordCalibrationConditionsCommand(id, new BigDecimal("20.1"), new BigDecimal("20.3"),
                new BigDecimal("55"), new BigDecimal("56"), null);
    }

    @Nested
    @DisplayName("Cuando un reporte admite una calibracion")
    class Aplicabilidad {

        @Test
        @DisplayName("el reporte de una orden de calibracion de un tipo con plantilla las admite y las guarda")
        void admite() {
            conPlantilla(UnaPlantilla.completa());
            ServiceReport reporte = unBorrador();

            ServiceReport guardado = service.recordConditions(condiciones(reporte.getId()));

            assertThat(guardado.esDeCalibracion()).isTrue();
            assertThat(guardado.getCalibracion().condiciones().temperaturaInicial()).isEqualByComparingTo("20.1");
            verify(serviceReportPersistencePort).save(reporte);
            verify(eventDispatcherPort).dispatch(any());
        }

        @Test
        @DisplayName("un tipo sin plantilla declarada no admite una calibracion")
        void tipoSinPlantilla() {
            conPlantilla(UnaPlantilla.vacia());
            ServiceReport reporte = unBorrador();

            assertThatThrownBy(() -> service.recordConditions(condiciones(reporte.getId())))
                    .isInstanceOf(CalibrationNotApplicableException.class)
                    .hasMessageContaining("plantilla");
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("una orden que no es de calibracion no admite una calibracion, aunque el tipo tenga plantilla")
        void ordenPreventiva() {
            conPlantilla(UnaPlantilla.completa());
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ServiceType.PREVENTIVO, ExecutionState.EN_EJECUCION, true));
            ServiceReport reporte = unBorrador();

            assertThatThrownBy(() -> service.recordConditions(condiciones(reporte.getId())))
                    .isInstanceOf(CalibrationNotApplicableException.class)
                    .hasMessageContaining("no es de calibración");
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("un reporte que ya tiene lecturas de verificacion no se mezcla con una calibracion")
        void conLecturasDeVerificacion() {
            conPlantilla(UnaPlantilla.completa());
            ServiceReport reporte = unBorrador();
            reporte.recordVerification(List.of(VerificationReading.of(
                    UUID.randomUUID(), UUID.randomUUID(), 1, BigDecimal.ONE, BigDecimal.ONE)));

            assertThatThrownBy(() -> service.recordConditions(condiciones(reporte.getId())))
                    .isInstanceOf(CalibrationNotApplicableException.class)
                    .hasMessageContaining("verificación");
        }

        @Test
        @DisplayName("uno que ya tiene su seccion sigue admitiendola aunque la orden se haya dejado de llamar de calibracion")
        void conSeccionPrevia() {
            conPlantilla(UnaPlantilla.completa());
            ServiceReport reporte = unBorrador();
            service.recordConditions(condiciones(reporte.getId()));
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ServiceType.PREVENTIVO, ExecutionState.EN_EJECUCION, true));

            assertThat(service.recordConditions(new RecordCalibrationConditionsCommand(
                            reporte.getId(), new BigDecimal("21"), null, null, null, null))
                    .getCalibracion().condiciones().temperaturaInicial()).isEqualByComparingTo("21");
        }

        @Test
        @DisplayName("un reporte que no existe no se encuentra")
        void inexistente() {
            UUID id = UUID.randomUUID();
            when(serviceReportPersistencePort.findById(id)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.recordConditions(condiciones(id)))
                    .isInstanceOf(ServiceReportNotFoundException.class);
        }

        @Test
        @DisplayName("la orden sin empezar no admite escribir: un reporte cuenta lo que se hizo")
        void ordenSinEmpezar() {
            conPlantilla(UnaPlantilla.completa());
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ServiceType.CALIBRACION, ExecutionState.CREADA, true));
            ServiceReport reporte = unBorrador();

            assertThatIllegalStateException().isThrownBy(() -> service.recordConditions(condiciones(reporte.getId())))
                    .withMessageContaining("no ha empezado");
        }

        @Test
        @DisplayName("la orden cancelada no admite escribir")
        void ordenCancelada() {
            conPlantilla(UnaPlantilla.completa());
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ServiceType.CALIBRACION, ExecutionState.EN_EJECUCION, false));
            ServiceReport reporte = unBorrador();

            assertThatIllegalStateException().isThrownBy(() -> service.recordConditions(condiciones(reporte.getId())))
                    .withMessageContaining("cancelada");
        }
    }

    @Nested
    @DisplayName("Las lecturas de un parametro contra la plantilla")
    class Lecturas {

        private CalibrationTemplate plantilla;
        private ServiceReport reporte;

        @BeforeEach
        void laPlantilla() {
            plantilla = UnaPlantilla.completa();
            conPlantilla(plantilla);
            reporte = unBorrador();
        }

        private UUID parametro() {
            return plantilla.getParametros().getFirst().id();
        }

        private RecordCalibrationParameterCommand.Point punto(UUID idPunto, String... valores) {
            ArrayList<RecordCalibrationParameterCommand.Reading> lecturas = new ArrayList<>();
            for (int i = 0; i < valores.length; i++) {
                lecturas.add(new RecordCalibrationParameterCommand.Reading(i + 1, new BigDecimal(valores[i])));
            }

            return new RecordCalibrationParameterCommand.Point(idPunto, null, lecturas);
        }

        private UUID puntoExactitud(int posicion) {
            return UnaPlantilla.punto(plantilla, 0, CalibrationShape.EXACTITUD, posicion).id();
        }

        @Test
        @DisplayName("las lecturas de puntos de la plantilla se guardan con la unidad del parametro")
        void registra() {
            ServiceReport guardado = service.recordParameter(new RecordCalibrationParameterCommand(reporte.getId(),
                    parametro(), new BigDecimal("0.1"), List.of(punto(puntoExactitud(0), "20.1"))));

            var registro = guardado.getCalibracion().parametro(parametro()).orElseThrow();
            assertThat(registro.idUnidad()).isEqualTo(UnaPlantilla.UNIDAD);
            assertThat(registro.resolucion()).isEqualByComparingTo("0.1");
            assertThat(registro.punto(puntoExactitud(0)).orElseThrow().valores()).hasSize(1);
            verify(eventDispatcherPort).dispatch(any());
        }

        @Test
        @DisplayName("un parametro que no es de la plantilla del tipo se rechaza con su propio error")
        void parametroAjeno() {
            UUID ajeno = UUID.randomUUID();

            assertThatThrownBy(() -> service.recordParameter(new RecordCalibrationParameterCommand(
                            reporte.getId(), ajeno, new BigDecimal("0.1"), List.of(punto(puntoExactitud(0), "20")))))
                    .isInstanceOf(CalibrationParameterNotFoundException.class);
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("un punto que no es del parametro se rechaza: un punto de otro parametro no sirve")
        void puntoAjeno() {
            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), parametro(), new BigDecimal("0.1"),
                                    List.of(punto(UUID.randomUUID(), "20")))))
                    .withMessageContaining("no es un punto de la plantilla");
        }

        @Test
        @DisplayName("un punto de otro parametro de la misma plantilla tampoco sirve")
        void puntoDeOtroParametro() {
            CalibrationTemplate dos = UnaPlantilla.dosParametros();
            conPlantilla(dos);
            UUID delSegundo = UnaPlantilla.punto(dos, 1, CalibrationShape.EXACTITUD, 0).id();

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), dos.getParametros().getFirst().id(),
                                    new BigDecimal("0.1"), List.of(punto(delSegundo, "20")))));
        }

        @Test
        @DisplayName("una lectura mas alla de las que la prueba declara se rechaza")
        void demasiadasLecturas() {
            // La exactitud lee una vez por punto: la lectura numero 2 sobra.
            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), parametro(), new BigDecimal("0.1"),
                                    List.of(punto(puntoExactitud(0), "20", "20.1")))))
                    .withMessageContaining("declara 1 lecturas");
        }

        @Test
        @DisplayName("la repetibilidad admite las lecturas que declara y ni una mas")
        void repetibilidad() {
            UUID repetibilidad = UnaPlantilla.punto(plantilla, 0, CalibrationShape.REPETIBILIDAD, 0).id();

            service.recordParameter(new RecordCalibrationParameterCommand(reporte.getId(), parametro(),
                    new BigDecimal("0.1"), List.of(punto(repetibilidad, "37.0", "37.1", "37.0"))));

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                    new RecordCalibrationParameterCommand(reporte.getId(), parametro(), new BigDecimal("0.1"),
                            List.of(punto(repetibilidad, "37.0", "37.1", "37.0", "37.2")))));
        }

        @Test
        @DisplayName("un punto sin lecturas se rechaza")
        void sinLecturas() {
            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                    new RecordCalibrationParameterCommand(reporte.getId(), parametro(), new BigDecimal("0.1"),
                            List.of(new RecordCalibrationParameterCommand.Point(puntoExactitud(0), null, List.of())))));
        }

        @Test
        @DisplayName("una tabla sin puntos borra las lecturas del parametro y guarda solo la resolucion (2026-12-11)")
        void tablaVacia() {
            service.recordParameter(new RecordCalibrationParameterCommand(reporte.getId(), parametro(),
                    new BigDecimal("0.1"), List.of(punto(puntoExactitud(0), "20.1"))));

            ServiceReport guardado = service.recordParameter(new RecordCalibrationParameterCommand(reporte.getId(),
                    parametro(), new BigDecimal("0.05"), null));

            var registro = guardado.getCalibracion().parametro(parametro()).orElseThrow();
            assertThat(registro.puntos()).isEmpty();
            assertThat(registro.resolucion()).isEqualByComparingTo("0.05");
            assertThat(registro.idUnidad()).isEqualTo(UnaPlantilla.UNIDAD);
        }

        @Test
        @DisplayName("sin resolucion ni puntos se rechaza y no se guarda nada (2026-12-11)")
        void sinResolucionNiPuntos() {
            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                    new RecordCalibrationParameterCommand(reporte.getId(), parametro(), null, List.of())));

            verify(serviceReportPersistencePort, never()).save(any(ServiceReport.class));
            verify(eventDispatcherPort, never()).dispatch(any());
        }

        @Test
        @DisplayName("puntos sin resolucion se siguen rechazando, y no se guarda nada (2026-12-11)")
        void puntosSinResolucion() {
            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), parametro(), null,
                                    List.of(punto(puntoExactitud(0), "20.1")))))
                    .withMessageContaining("resolución");

            verify(serviceReportPersistencePort, never()).save(any(ServiceReport.class));
            verify(eventDispatcherPort, never()).dispatch(any());
        }

        @Test
        @DisplayName("la resolucion sola tambien tiene que ser mayor que cero (2026-12-11)")
        void resolucionSolaNoPositiva() {
            for (String resolucion : List.of("0", "-0.1", "0.0000001")) {
                assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                        new RecordCalibrationParameterCommand(reporte.getId(), parametro(), new BigDecimal(resolucion),
                                List.of())));
            }

            verify(serviceReportPersistencePort, never()).save(any(ServiceReport.class));
        }

        @Test
        @DisplayName("guardar la misma resolucion sola dos veces solo guarda y avisa la primera (2026-12-11)")
        void mismaResolucionDosVeces() {
            service.recordParameter(new RecordCalibrationParameterCommand(reporte.getId(), parametro(),
                    new BigDecimal("0.1"), List.of()));
            service.recordParameter(new RecordCalibrationParameterCommand(reporte.getId(), parametro(),
                    new BigDecimal("0.10"), null));

            verify(eventDispatcherPort, times(1)).dispatch(any());
        }

        @Test
        @DisplayName("un punto sin la lectura del patron ni lecturas del equipo se rechaza, y no se guarda (V71)")
        void niPatronNiLecturas() {
            CalibrationTemplate libres = UnaPlantilla.conPuntosLibres();
            conPlantilla(libres);
            UUID libre = UnaPlantilla.punto(libres, 0, CalibrationShape.EXACTITUD, 0).id();

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), libres.getParametros().getFirst().id(),
                                    new BigDecimal("0.1"),
                                    List.of(new RecordCalibrationParameterCommand.Point(libre, null, null)))))
                    .withMessageContaining("no trae la lectura del patrón ni ninguna lectura");
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("un nominal o una posicion vacios se rechazan sin pedir la lectura del patron, que no admiten (V71)")
        void nominalOPosicionSinLecturas() {
            UUID centro = UnaPlantilla.punto(plantilla, 0, CalibrationShape.POSICIONES, 0).id();

            for (UUID vacio : List.of(puntoExactitud(0), centro)) {
                assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                                new RecordCalibrationParameterCommand(reporte.getId(), parametro(),
                                        new BigDecimal("0.1"),
                                        List.of(new RecordCalibrationParameterCommand.Point(vacio, null, null)))))
                        .withMessage("El punto " + vacio + " no trae ninguna lectura del equipo");
            }
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("la lectura del patron en un punto con valor nominal se rechaza: la referencia es el nominal (V71)")
        void lecturaPatronEnUnNominal() {
            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), parametro(), new BigDecimal("0.1"),
                                    List.of(new RecordCalibrationParameterCommand.Point(puntoExactitud(0),
                                            new BigDecimal("20.05"), List.of(new RecordCalibrationParameterCommand
                                                    .Reading(1, new BigDecimal("20.1"))))))))
                    .withMessageContaining("tiene valor nominal");
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("la lectura del patron en una posicion se rechaza: la referencia es la carga (V71)")
        void lecturaPatronEnUnaPosicion() {
            UUID centro = UnaPlantilla.punto(plantilla, 0, CalibrationShape.POSICIONES, 0).id();

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), parametro(), new BigDecimal("0.1"),
                                    List.of(new RecordCalibrationParameterCommand.Point(centro,
                                            new BigDecimal("100"), List.of(new RecordCalibrationParameterCommand
                                                    .Reading(1, new BigDecimal("100.1"))))))))
                    .withMessageContaining("es una posición");
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("en un punto libre de exactitud la lectura del patron se guarda con las lecturas (V71), y en uno de"
                + " repetibilidad las de cada toma, tambien solas (2026-12-15)")
        void lecturaPatronEnUnPuntoLibre() {
            CalibrationTemplate libres = UnaPlantilla.conPuntosLibres();
            conPlantilla(libres);
            UUID x1 = UnaPlantilla.punto(libres, 0, CalibrationShape.EXACTITUD, 0).id();
            UUID r1 = UnaPlantilla.punto(libres, 0, CalibrationShape.REPETIBILIDAD, 0).id();
            UUID idParametro = libres.getParametros().getFirst().id();

            ServiceReport guardado = service.recordParameter(new RecordCalibrationParameterCommand(reporte.getId(),
                    idParametro, new BigDecimal("0.1"), List.of(
                            new RecordCalibrationParameterCommand.Point(x1, new BigDecimal("-18.4"), List.of(
                                    new RecordCalibrationParameterCommand.Reading(1, new BigDecimal("-18.1")))),
                            new RecordCalibrationParameterCommand.Point(r1, null, List.of(), tomas("19.4", "19.5")))));

            var registro = guardado.getCalibracion().parametro(idParametro).orElseThrow();
            assertThat(registro.punto(x1).orElseThrow().lecturaPatron()).isEqualByComparingTo("-18.4");
            assertThat(registro.punto(x1).orElseThrow().valores()).hasSize(1);
            assertThat(registro.punto(x1).orElseThrow().lecturasPatron()).isEmpty();
            assertThat(registro.punto(r1).orElseThrow().lecturaPatron()).isNull();
            assertThat(registro.punto(r1).orElseThrow().lecturas()).isEmpty();
            List<PointReading> delPatron = registro.punto(r1).orElseThrow().lecturasPatron();
            assertThat(delPatron).extracting(PointReading::secuencia).containsExactly(1, 2);
            assertThat(delPatron.get(0).valor()).isEqualByComparingTo("19.4");
            assertThat(delPatron.get(1).valor()).isEqualByComparingTo("19.5");
        }

        /** Las lecturas de la 1 en adelante. */
        private static List<RecordCalibrationParameterCommand.Reading> tomas(String... valores) {
            List<RecordCalibrationParameterCommand.Reading> lecturas = new java.util.ArrayList<>();
            for (int i = 0; i < valores.length; i++) {
                lecturas.add(new RecordCalibrationParameterCommand.Reading(i + 1, new BigDecimal(valores[i])));
            }

            return lecturas;
        }

        @Test
        @DisplayName("una toma con el patron y el equipo, otra con solo el patron y otra con solo el equipo se guardan"
                + " tal cual: es un borrador a medias")
        void tomasAMedias() {
            CalibrationTemplate libres = UnaPlantilla.conPuntosLibres();
            conPlantilla(libres);
            UUID r1 = UnaPlantilla.punto(libres, 0, CalibrationShape.REPETIBILIDAD, 0).id();
            UUID idParametro = libres.getParametros().getFirst().id();

            ServiceReport guardado = service.recordParameter(new RecordCalibrationParameterCommand(reporte.getId(),
                    idParametro, new BigDecimal("0.1"), List.of(new RecordCalibrationParameterCommand.Point(r1, null,
                            List.of(new RecordCalibrationParameterCommand.Reading(1, new BigDecimal("20.4")),
                                    new RecordCalibrationParameterCommand.Reading(3, new BigDecimal("20.5"))),
                            List.of(new RecordCalibrationParameterCommand.Reading(1, new BigDecimal("19.4")),
                                    new RecordCalibrationParameterCommand.Reading(2, new BigDecimal("-0.5")))))));

            var punto = guardado.getCalibracion().parametro(idParametro).orElseThrow().punto(r1).orElseThrow();
            assertThat(punto.lecturas()).extracting(PointReading::secuencia).containsExactly(1, 3);
            assertThat(punto.lecturasPatron()).extracting(PointReading::secuencia).containsExactly(1, 2);
        }

        @Test
        @DisplayName("la lectura unica del patron en un punto de repetibilidad se rechaza: va en cada toma")
        void lecturaUnicaEnLaRepetibilidad() {
            CalibrationTemplate libres = UnaPlantilla.conPuntosLibres();
            conPlantilla(libres);
            UUID r1 = UnaPlantilla.punto(libres, 0, CalibrationShape.REPETIBILIDAD, 0).id();

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), libres.getParametros().getFirst().id(),
                                    new BigDecimal("0.1"), List.of(new RecordCalibrationParameterCommand.Point(r1,
                                            new BigDecimal("19.4"), tomas("20.4"))))))
                    .withMessageContaining("es de repetibilidad: el patrón se lee en cada toma, en lecturasPatron");
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("las lecturas del patron por toma se rechazan en un punto de exactitud, con nominal o en una"
                + " posicion, diciendo por que")
        void porTomaDondeNoCabe() {
            CalibrationTemplate libres = UnaPlantilla.conPuntosLibres();
            conPlantilla(libres);
            UUID idParametro = libres.getParametros().getFirst().id();
            UUID x1 = UnaPlantilla.punto(libres, 0, CalibrationShape.EXACTITUD, 0).id();
            UUID nominal = UnaPlantilla.punto(libres, 0, CalibrationShape.EXACTITUD, 1).id();

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), idParametro, new BigDecimal("0.1"),
                                    List.of(new RecordCalibrationParameterCommand.Point(x1, null, tomas("19.6"),
                                            tomas("19.4"))))))
                    .withMessageContaining("es de exactitud: el patrón se lee una vez por punto, en lecturaPatron");
            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), idParametro, new BigDecimal("0.1"),
                                    List.of(new RecordCalibrationParameterCommand.Point(nominal, null, tomas("37.1"),
                                            tomas("37"))))))
                    .withMessageContaining("tiene valor nominal: se compara contra él y no lleva lecturas del patrón");

            CalibrationTemplate completa = UnaPlantilla.completa();
            conPlantilla(completa);
            UUID centro = UnaPlantilla.punto(completa, 0, CalibrationShape.POSICIONES, 0).id();
            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), completa.getParametros().getFirst().id(),
                                    new BigDecimal("0.1"), List.of(new RecordCalibrationParameterCommand.Point(centro,
                                            null, tomas("100.1"), tomas("100"))))))
                    .withMessageContaining("es una posición: se compara contra la carga de la prueba y no lleva"
                            + " lecturas del patrón");
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("una toma del patron mas alla de las repeticiones de la prueba se rechaza")
        void tomaDelPatronDeMas() {
            CalibrationTemplate libres = UnaPlantilla.conPuntosLibres();
            conPlantilla(libres);
            UUID r1 = UnaPlantilla.punto(libres, 0, CalibrationShape.REPETIBILIDAD, 0).id();

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), libres.getParametros().getFirst().id(),
                                    new BigDecimal("0.1"), List.of(new RecordCalibrationParameterCommand.Point(r1, null,
                                            tomas("20.4"), tomas("19.4", "19.4", "19.4", "19.4"))))))
                    .withMessageContaining("declara 3 lecturas, y se recibió la del patrón número 4");
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("una toma del patron repetida en un punto se rechaza, y no se guarda nada")
        void tomaDelPatronRepetida() {
            CalibrationTemplate libres = UnaPlantilla.conPuntosLibres();
            conPlantilla(libres);
            UUID r1 = UnaPlantilla.punto(libres, 0, CalibrationShape.REPETIBILIDAD, 0).id();

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), libres.getParametros().getFirst().id(),
                                    new BigDecimal("0.1"), List.of(new RecordCalibrationParameterCommand.Point(r1, null,
                                            tomas("20.4"), List.of(
                                                    new RecordCalibrationParameterCommand.Reading(2, new BigDecimal("19.4")),
                                                    new RecordCalibrationParameterCommand.Reading(2, new BigDecimal("19.5"))))))))
                    .withMessageContaining("La lectura del patrón número 2 del punto " + r1 + " está dos veces");
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("un punto de repetibilidad sin nada del patron ni del equipo se rechaza nombrando los dos")
        void tomaVacia() {
            CalibrationTemplate libres = UnaPlantilla.conPuntosLibres();
            conPlantilla(libres);
            UUID r1 = UnaPlantilla.punto(libres, 0, CalibrationShape.REPETIBILIDAD, 0).id();

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                            new RecordCalibrationParameterCommand(reporte.getId(), libres.getParametros().getFirst().id(),
                                    new BigDecimal("0.1"), List.of(new RecordCalibrationParameterCommand.Point(r1, null,
                                            List.of(), List.of())))))
                    .withMessageContaining("no trae ninguna lectura del patrón ni del equipo");
        }

        @Test
        @DisplayName("un punto libre con lecturas y sin la del patron se admite: es un borrador a medias (V71)")
        void puntoLibreSinLaLecturaDelPatron() {
            CalibrationTemplate libres = UnaPlantilla.conPuntosLibres();
            conPlantilla(libres);
            UUID x1 = UnaPlantilla.punto(libres, 0, CalibrationShape.EXACTITUD, 0).id();
            UUID idParametro = libres.getParametros().getFirst().id();

            ServiceReport guardado = service.recordParameter(new RecordCalibrationParameterCommand(reporte.getId(),
                    idParametro, new BigDecimal("0.1"), List.of(punto(x1, "4.6"))));

            assertThat(guardado.getCalibracion().parametro(idParametro).orElseThrow().punto(x1).orElseThrow()
                    .lecturaPatron()).isNull();
        }

        @Test
        @DisplayName("la resolucion es obligatoria para registrar lecturas")
        void sinResolucion() {
            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                    new RecordCalibrationParameterCommand(reporte.getId(), parametro(), null,
                            List.of(punto(puntoExactitud(0), "20")))));
        }

        @Test
        @DisplayName("tambien se aplica la regla de cuando admite una calibracion")
        void noAplicable() {
            conPlantilla(UnaPlantilla.vacia());

            assertThatThrownBy(() -> service.recordParameter(new RecordCalibrationParameterCommand(reporte.getId(),
                            parametro(), new BigDecimal("0.1"), List.of(punto(puntoExactitud(0), "20")))))
                    .isInstanceOf(CalibrationNotApplicableException.class);
        }
    }

    @Nested
    @DisplayName("Los patrones de un parametro")
    class Patrones {

        private CalibrationTemplate plantilla;
        private ServiceReport reporte;
        private UUID parametro;

        @BeforeEach
        void laPlantilla() {
            plantilla = UnaPlantilla.completa();
            conPlantilla(plantilla);
            reporte = unBorrador();
            parametro = plantilla.getParametros().getFirst().id();
        }

        /** Un patron del catalogo con la incertidumbre dicha para la unidad del parametro. */
        private ReferenceStandard unPatron(String incertidumbre, String k) {
            ReferenceStandard patron = ReferenceStandard.create("Termometro patron", "Fluke", "S-1", "CAL-9",
                    LocalDate.of(2027, 6, 1),
                    new ReferenceStandardSheet("9100", "TP-01", "-20 a 120 C", "0.01", LocalDate.of(2026, 5, 2), "Metrolab"));
            patron.declareUncertainties(List.of(new StandardUncertainty(
                    UnaPlantilla.UNIDAD, new BigDecimal(incertidumbre), new BigDecimal(k))));

            return patron;
        }

        private void admitir(ReferenceStandard patron) {
            lenient().when(referenceStandardServicePort.findById(patron.getId())).thenReturn(patron);
            lenient().when(calibrationParameterStandardsServicePort.standardsOfTemplate(any())).thenReturn(List.of(
                    CalibrationParameterStandards.rehydrate(parametro, List.of(patron.getId()))));
        }

        @Test
        @DisplayName("elegirlo copia su ficha, su incertidumbre y su k, y la fecha de hoy")
        void copia() {
            ReferenceStandard patron = unPatron("0.3", "2");
            admitir(patron);

            ServiceReport guardado = service.useStandard(new UseCalibrationStandardCommand(
                    reporte.getId(), parametro, patron.getId()));

            CalibrationStandardCopy copia =
                    guardado.getCalibracion().parametro(parametro).orElseThrow().patron(patron.getId()).orElseThrow();
            assertThat(copia.nombre()).isEqualTo("Termometro patron");
            assertThat(copia.serie()).isEqualTo("S-1");
            assertThat(copia.certificado()).isEqualTo("CAL-9");
            assertThat(copia.vencimiento()).isEqualTo(LocalDate.of(2027, 6, 1));
            assertThat(copia.modelo()).isEqualTo("9100");
            assertThat(copia.codigoInterno()).isEqualTo("TP-01");
            assertThat(copia.rango()).isEqualTo("-20 a 120 C");
            assertThat(copia.resolucion()).isEqualTo("0.01");
            assertThat(copia.empresaCalibradora()).isEqualTo("Metrolab");
            assertThat(copia.incertidumbre()).isEqualByComparingTo("0.3");
            assertThat(copia.factorCobertura()).isEqualByComparingTo("2");
            assertThat(copia.copiado()).isEqualTo(LocalDate.now(reloj));
            assertThat(copia.desdeOrden()).isFalse();
        }

        @Test
        @DisplayName("elegirlo otra vez con el certificado renovado refresca la copia")
        void refresca() {
            ReferenceStandard viejo = unPatron("0.3", "2");
            admitir(viejo);
            service.useStandard(new UseCalibrationStandardCommand(reporte.getId(), parametro, viejo.getId()));
            ReferenceStandard renovado = ReferenceStandard.rehydrate(viejo.getId(), viejo.getNombre(), viejo.getMarca(),
                    viejo.getSerie(), "CAL-10", LocalDate.of(2028, 6, 1), viejo.getFicha(), true,
                    List.of(new StandardUncertainty(UnaPlantilla.UNIDAD, new BigDecimal("0.5"), new BigDecimal("2"))));
            admitir(renovado);

            ServiceReport guardado = service.useStandard(new UseCalibrationStandardCommand(
                    reporte.getId(), parametro, viejo.getId()));

            CalibrationStandardCopy copia =
                    guardado.getCalibracion().parametro(parametro).orElseThrow().patron(viejo.getId()).orElseThrow();
            assertThat(copia.certificado()).isEqualTo("CAL-10");
            assertThat(copia.incertidumbre()).isEqualByComparingTo("0.5");
            assertThat(guardado.getCalibracion().parametro(parametro).orElseThrow().patrones()).hasSize(1);
        }

        @Test
        @DisplayName("un patron retirado no se elige")
        void retirado() {
            ReferenceStandard patron = unPatron("0.3", "2");
            ReferenceStandard retirado = ReferenceStandard.rehydrate(patron.getId(), patron.getNombre(), null,
                    patron.getSerie(), "CAL-9", LocalDate.of(2027, 6, 1), patron.getFicha(), false,
                    patron.getIncertidumbres());
            admitir(retirado);

            assertThatIllegalArgumentException().isThrownBy(() -> service.useStandard(
                            new UseCalibrationStandardCommand(reporte.getId(), parametro, patron.getId())))
                    .withMessageContaining("retirado");
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("un patron que el catalogo no admite para ese parametro no se elige, aunque tenga incertidumbre")
        void noAdmitido() {
            ReferenceStandard patron = unPatron("0.3", "2");
            when(referenceStandardServicePort.findById(patron.getId())).thenReturn(patron);
            // El catalogo admite otro patron, no este.
            when(calibrationParameterStandardsServicePort.standardsOfTemplate(any())).thenReturn(List.of(
                    CalibrationParameterStandards.rehydrate(parametro, List.of(UUID.randomUUID()))));

            assertThatIllegalArgumentException().isThrownBy(() -> service.useStandard(
                            new UseCalibrationStandardCommand(reporte.getId(), parametro, patron.getId())))
                    .withMessageContaining("no es de los que el catálogo admite");
        }

        @Test
        @DisplayName("un patron admitido solo para otro parametro no se elige en este")
        void admitidoEnOtroParametro() {
            CalibrationTemplate dos = UnaPlantilla.dosParametros();
            conPlantilla(dos);
            UUID primero = dos.getParametros().get(0).id();
            UUID segundo = dos.getParametros().get(1).id();
            ReferenceStandard patron = unPatron("0.3", "2");
            when(referenceStandardServicePort.findById(patron.getId())).thenReturn(patron);
            when(calibrationParameterStandardsServicePort.standardsOfTemplate(any())).thenReturn(List.of(
                    CalibrationParameterStandards.rehydrate(primero, List.of()),
                    CalibrationParameterStandards.rehydrate(segundo, List.of(patron.getId()))));

            assertThatIllegalArgumentException().isThrownBy(() -> service.useStandard(
                    new UseCalibrationStandardCommand(reporte.getId(), primero, patron.getId())));
        }

        @Test
        @DisplayName("un patron sin incertidumbre en la unidad del parametro no se elige")
        void sinIncertidumbre() {
            ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Patron", null, "S-2", "CAL-1",
                    LocalDate.of(2027, 6, 1), ReferenceStandardSheet.VACIA, true,
                    // Declara una incertidumbre, pero en otra unidad.
                    List.of(new StandardUncertainty(UUID.randomUUID(), new BigDecimal("0.3"), new BigDecimal("2"))));
            admitir(patron);

            assertThatIllegalArgumentException().isThrownBy(() -> service.useStandard(
                            new UseCalibrationStandardCommand(reporte.getId(), parametro, patron.getId())))
                    .withMessageContaining("no declara incertidumbre en la unidad");
        }

        @Test
        @DisplayName("un parametro que no es de la plantilla no admite patrones")
        void parametroAjeno() {
            ReferenceStandard patron = unPatron("0.3", "2");
            admitir(patron);

            assertThatThrownBy(() -> service.useStandard(
                            new UseCalibrationStandardCommand(reporte.getId(), UUID.randomUUID(), patron.getId())))
                    .isInstanceOf(CalibrationParameterNotFoundException.class);
        }

        @Test
        @DisplayName("un patron que no existe en el catalogo se rechaza con el error del catalogo")
        void inexistente() {
            UUID id = UUID.randomUUID();
            when(referenceStandardServicePort.findById(id)).thenThrow(new ReferenceStandardNotFoundException(id));

            assertThatThrownBy(() -> service.useStandard(new UseCalibrationStandardCommand(reporte.getId(), parametro, id)))
                    .isInstanceOf(ReferenceStandardNotFoundException.class);
        }

        @Test
        @DisplayName("uno vencido se puede elegir: la vigencia se comprueba al cerrar, sobre la copia")
        void vencidoSePuedeElegir() {
            ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Patron", null, "S-3", "CAL-1",
                    LocalDate.now().minusDays(1), ReferenceStandardSheet.VACIA, true,
                    List.of(new StandardUncertainty(UnaPlantilla.UNIDAD, new BigDecimal("0.3"), new BigDecimal("2"))));
            admitir(patron);

            ServiceReport guardado = service.useStandard(new UseCalibrationStandardCommand(
                    reporte.getId(), parametro, patron.getId()));

            assertThat(guardado.getCalibracion().parametro(parametro).orElseThrow().patron(patron.getId())).isPresent();
        }

        @Test
        @DisplayName("tambien se aplica la regla de cuando admite una calibracion")
        void noAplicable() {
            ReferenceStandard patron = unPatron("0.3", "2");
            admitir(patron);
            conPlantilla(UnaPlantilla.vacia());

            assertThatThrownBy(() -> service.useStandard(
                            new UseCalibrationStandardCommand(reporte.getId(), parametro, patron.getId())))
                    .isInstanceOf(CalibrationNotApplicableException.class);
        }

        @Test
        @DisplayName("el dia de la copia es el de la zona de la empresa, no el del servidor")
        void copiaConElDiaDeBogota() {
            // Es el 11 de diciembre en UTC y todavia el 10 a las diez de la noche en Bogota.
            ReflectionTestUtils.setField(service, "reloj",
                    Clock.fixed(Instant.parse("2026-12-11T03:00:00Z"), ZoneId.of("America/Bogota")));
            ReferenceStandard patron = unPatron("0.3", "2");
            admitir(patron);

            ServiceReport guardado = service.useStandard(new UseCalibrationStandardCommand(
                    reporte.getId(), parametro, patron.getId()));

            assertThat(guardado.getCalibracion().parametro(parametro).orElseThrow().patron(patron.getId())
                    .orElseThrow().copiado()).isEqualTo(LocalDate.of(2026, 12, 10));
        }

        @Test
        @DisplayName("la copia queda en la unidad del parametro, la de la incertidumbre que se uso")
        void copiaEnLaUnidadDelParametro() {
            ReferenceStandard patron = unPatron("0.3", "2");
            admitir(patron);

            ServiceReport guardado = service.useStandard(new UseCalibrationStandardCommand(
                    reporte.getId(), parametro, patron.getId()));

            assertThat(guardado.getCalibracion().parametro(parametro).orElseThrow().patron(patron.getId())
                    .orElseThrow().idUnidad()).isEqualTo(UnaPlantilla.UNIDAD);
        }

        @Test
        @DisplayName("si la plantilla cambio la unidad del parametro (kPa a mmHg), reenviarlo suelta los patrones: hay que elegirlos otra vez")
        void cambioDeUnidad() {
            ReferenceStandard patron = unPatron("0.3", "2");
            admitir(patron);
            service.useStandard(new UseCalibrationStandardCommand(reporte.getId(), parametro, patron.getId()));
            UUID mmhg = UUID.randomUUID();
            // La misma plantilla con el mismo parametro, ahora en otra unidad.
            CalibrationTemplate enMmhg = plantilla;
            enMmhg.declare(enMmhg.getNombre(), "Metodo", List.of(new CalibrationTemplate
                    .ParameterDraft(parametro, "Temperatura", mmhg, false, List.of(
                            new CalibrationTemplate.TestDraft(
                                    CalibrationShape.EXACTITUD, null, null, List.of(
                                            new CalibrationTemplate
                                                    .PointDraft(new BigDecimal("20"), null, new BigDecimal("0.5"),
                                                            false)))))));
            enMmhg.pullEvents();
            conPlantilla(enMmhg);
            UUID punto = enMmhg.getParametros().getFirst().pruebas().getFirst().puntos().getFirst().id();

            ServiceReport guardado = service.recordParameter(new RecordCalibrationParameterCommand(reporte.getId(),
                    parametro, new BigDecimal("1"), List.of(new RecordCalibrationParameterCommand.Point(punto, null,
                            List.of(new RecordCalibrationParameterCommand.Reading(1, new BigDecimal("750")))))));

            ParameterRecord registrado = guardado.getCalibracion().parametro(parametro).orElseThrow();
            assertThat(registrado.idUnidad()).isEqualTo(mmhg);
            assertThat(registrado.patrones()).isEmpty();
        }

        @Test
        @DisplayName("quitarlo lo saca del parametro, y quitar uno que no esta no cambia nada")
        void quitar() {
            ReferenceStandard patron = unPatron("0.3", "2");
            admitir(patron);
            service.useStandard(new UseCalibrationStandardCommand(reporte.getId(), parametro, patron.getId()));

            service.removeStandard(new RemoveCalibrationStandardCommand(reporte.getId(), parametro, UUID.randomUUID()));
            assertThat(reporte.getCalibracion().parametro(parametro).orElseThrow().patrones()).hasSize(1);

            service.removeStandard(new RemoveCalibrationStandardCommand(reporte.getId(), parametro, patron.getId()));
            assertThat(reporte.getCalibracion().parametros()).isEmpty();
        }
    }

    @Nested
    @DisplayName("La vista de la calibracion")
    class Vista {

        private final CalibrationSnapshots fotografiador = UnaFotografia.fotografiador();
        private CalibrationTemplate plantilla;
        private UUID parametro;

        @BeforeEach
        void laPlantilla() {
            plantilla = UnaPlantilla.completa();
            conPlantilla(plantilla);
            parametro = plantilla.getParametros().getFirst().id();
            lenient().when(calibrationSnapshots.of(any(CalibrationTemplate.class)))
                    .thenAnswer(invocacion -> fotografiador.of(invocacion.getArgument(0)));
        }

        private ServiceReport borrador() {
            ServiceReport reporte = unBorrador();
            when(serviceReportServicePort.findById(reporte.getId(), ReadScope.unrestricted())).thenReturn(reporte);

            return reporte;
        }

        /** Un reporte cerrado del mismo equipo, con una resolucion registrada para el parametro. */
        private ServiceReport cerrado(LocalDateTime finalizado, UUID unidad, String resolucion, boolean activo) {
            return ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.FINALIZADO, null, null,
                    "Hecho", null, null, null, List.of(), null, null, List.of(), null, null, finalizado, List.of(),
                    List.of(), activo, null, false, null, null,
                    new CalibrationRecord(AmbientConditions.empty(), List.of(new ParameterRecord(parametro, unidad,
                            new BigDecimal(resolucion), List.of(), List.of()))));
        }

        @Test
        @DisplayName("un borrador sin nada registrado enseña la plantilla entera y usa el alcance pedido")
        void borradorVacio() {
            ServiceReport reporte = borrador();

            CalibrationView vista = service.view(reporte.getId(), ReadScope.unrestricted());

            assertThat(vista.estado()).isEqualTo(ReportState.BORRADOR);
            assertThat(vista.congelado()).isFalse();
            assertThat(vista.metodo()).isEqualTo("Comparacion directa contra el patron");
            assertThat(vista.reglaDecision()).isEqualTo("ACEPTACION_SIMPLE");
            assertThat(vista.calculo()).isEqualTo("GUM-1");
            assertThat(vista.evaluacion().parametros().getFirst().unidad()).isEqualTo("°C");
            assertThat(vista.evaluacion().puntosTotales()).isEqualTo(5);
            assertThat(vista.evaluacion().completo()).isFalse();
            verify(serviceReportServicePort).findById(reporte.getId(), ReadScope.unrestricted());
        }

        @Test
        @DisplayName("un reporte de un tipo sin plantilla no es una calibracion: 409")
        void noAplicable() {
            conPlantilla(UnaPlantilla.vacia());
            ServiceReport reporte = borrador();

            assertThatThrownBy(() -> service.view(reporte.getId(), ReadScope.unrestricted()))
                    .isInstanceOf(CalibrationNotApplicableException.class);
        }

        @Test
        @DisplayName("sugiere la resolucion del ultimo reporte cerrado del equipo, sin guardarla")
        void resolucionAnterior() {
            ServiceReport reporte = borrador();
            when(serviceReportPersistencePort.findByEquipment(EQUIPO)).thenReturn(List.of(
                    cerrado(LocalDateTime.of(2026, 1, 1, 8, 0), UnaPlantilla.UNIDAD, "0.5", true),
                    cerrado(LocalDateTime.of(2026, 6, 1, 8, 0), UnaPlantilla.UNIDAD, "0.1", true)));

            CalibrationView vista = service.view(reporte.getId(), ReadScope.unrestricted());

            assertThat(vista.evaluacion().parametros().getFirst().resolucionAnterior()).isEqualByComparingTo("0.1");
            assertThat(vista.evaluacion().parametros().getFirst().resolucion()).isNull();
            assertThat(reporte.esDeCalibracion()).isFalse();
        }

        @Test
        @DisplayName("la sugerencia no sale de un reporte retirado, de otra unidad ni de uno que no es de calibracion")
        void resolucionAnteriorDescartes() {
            ServiceReport reporte = borrador();
            ServiceReport sinCalibracion = ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO,
                    ReportState.FINALIZADO, null, null, "Hecho", null, null, null, List.of(), null, null, List.of(),
                    null, null, LocalDateTime.of(2026, 9, 1, 8, 0), List.of(), List.of(), true, null, false, null, null,
                    null);
            when(serviceReportPersistencePort.findByEquipment(EQUIPO)).thenReturn(List.of(
                    cerrado(LocalDateTime.of(2026, 8, 1, 8, 0), UnaPlantilla.UNIDAD, "0.3", false),
                    cerrado(LocalDateTime.of(2026, 7, 1, 8, 0), UUID.randomUUID(), "0.4", true),
                    sinCalibracion));

            CalibrationView vista = service.view(reporte.getId(), ReadScope.unrestricted());

            assertThat(vista.evaluacion().parametros().getFirst().resolucionAnterior()).isNull();
        }

        @Test
        @DisplayName("el borrador mismo no se sugiere a si mismo")
        void noSeSugiereASiMismo() {
            ServiceReport reporte = borrador();
            UUID punto = UnaPlantilla.punto(plantilla, 0, CalibrationShape.EXACTITUD, 0).id();
            reporte.recordCalibration(parametro, UnaPlantilla.UNIDAD, new BigDecimal("0.7"), List.of(
                    new PointRecord(punto, null, List.of(new PointReading(1, new BigDecimal("20"))))));
            when(serviceReportPersistencePort.findByEquipment(EQUIPO)).thenReturn(List.of(reporte));

            CalibrationView vista = service.view(reporte.getId(), ReadScope.unrestricted());

            assertThat(vista.evaluacion().parametros().getFirst().resolucionAnterior()).isNull();
            assertThat(vista.evaluacion().parametros().getFirst().resolucion()).isEqualByComparingTo("0.7");
        }

        @Test
        @DisplayName("uno cerrado se lee de la plantilla que congelo su documento, no de la de hoy")
        void cerradoDelDocumento() {
            var congelada = fotografiador.of(plantilla);
            // La plantilla de hoy es otra: si la vista la consultara, diria otra cosa.
            conPlantilla(UnaPlantilla.soloExactitud());
            ReportDocument base = UnDocumento.CUALQUIERA;
            ReportDocument documento = new ReportDocument(base.version(), base.orden(), base.cliente(), base.equipo(),
                    base.verificaciones(), base.empresa(), base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(),
                    base.patrones(), congelada);
            ServiceReport cerrado = ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.FINALIZADO,
                    null, null, "Hecho", null, null, null, List.of(), null, null, List.of(), null, null,
                    LocalDateTime.of(2026, 12, 1, 8, 0), List.of(), List.of(), true, documento, false, null, null,
                    new CalibrationRecord(AmbientConditions.empty(), List.of()));
            when(serviceReportServicePort.findById(cerrado.getId(), ReadScope.unrestricted())).thenReturn(cerrado);

            CalibrationView vista = service.view(cerrado.getId(), ReadScope.unrestricted());

            assertThat(vista.congelado()).isTrue();
            assertThat(vista.estado()).isEqualTo(ReportState.FINALIZADO);
            assertThat(vista.evaluacion().puntosTotales()).isEqualTo(5);
            verify(calibrationTemplateServicePort, never()).templateOf(any());
            verify(serviceReportPersistencePort, never()).findByEquipment(any());
        }

        /** Un reporte cerrado en ese instante, con el documento que congelo la plantilla y el patron copiado. */
        private ServiceReport cerradoCon(
                LocalDateTime finalizado, ServiceResult resultado, LocalDate vencimientoDelPatron, boolean conDocumento) {
            var base = UnDocumento.CUALQUIERA;
            var documento = new ReportDocument(base.version(),
                    base.orden(), base.cliente(), base.equipo(), base.verificaciones(), base.empresa(),
                    base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(), base.patrones(),
                    conDocumento ? fotografiador.of(plantilla) : null);
            CalibrationStandardCopy copia = new CalibrationStandardCopy(UUID.randomUUID(), UnaPlantilla.UNIDAD, false,
                    LocalDate.of(2026, 1, 1), "Patron", null, "S-1", "CAL-1", vencimientoDelPatron, null, null, null,
                    null, null, null, new BigDecimal("0.3"), new BigDecimal("2"));

            return ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.FINALIZADO, null, null,
                    "Hecho", null, null, null, List.of(), null, null, List.of(), null, resultado, finalizado,
                    List.of(), List.of(), true, documento, false, null, null,
                    new CalibrationRecord(AmbientConditions.empty(), List.of(new ParameterRecord(parametro,
                            UnaPlantilla.UNIDAD, null, List.of(copia), List.of()))));
        }

        @Test
        @DisplayName("un certificado se juzga contra el dia del cierre en uno cerrado: el que vencio despues no estaba vencido")
        void vigenteEsElDiaDelCierre() {
            // Se cerro el 1 de junio con el certificado vigente hasta el 15: hoy ya vencio, y el informe no lo dice.
            ServiceReport cerrado = cerradoCon(LocalDateTime.of(2026, 6, 1, 8, 0), ServiceResult.FUERA_DE_SERVICIO,
                    LocalDate.of(2026, 6, 15), true);
            when(serviceReportServicePort.findById(cerrado.getId(), ReadScope.unrestricted())).thenReturn(cerrado);

            CalibrationView vista = service.view(cerrado.getId(), ReadScope.unrestricted());

            assertThat(vista.evaluacion().parametros().getFirst().patrones()).singleElement()
                    .satisfies(patron -> assertThat(patron.vigente()).isTrue());
        }

        @Test
        @DisplayName("y el que ya estaba vencido el dia del cierre sigue diciendo que lo estaba")
        void vencidoElDiaDelCierre() {
            ServiceReport cerrado = cerradoCon(LocalDateTime.of(2026, 6, 16, 8, 0), ServiceResult.FUERA_DE_SERVICIO,
                    LocalDate.of(2026, 6, 15), true);
            when(serviceReportServicePort.findById(cerrado.getId(), ReadScope.unrestricted())).thenReturn(cerrado);

            CalibrationView vista = service.view(cerrado.getId(), ReadScope.unrestricted());

            assertThat(vista.evaluacion().parametros().getFirst().patrones()).singleElement()
                    .satisfies(patron -> assertThat(patron.vigente()).isFalse());
        }

        @Test
        @DisplayName("uno cerrado cuyo informe no congelo una plantilla de calibracion no es una calibracion: 409, sin mirar la de hoy")
        void cerradoSinPlantillaCongelada() {
            ServiceReport cerrado = cerradoCon(LocalDateTime.of(2026, 6, 1, 8, 0), ServiceResult.OPERATIVO,
                    LocalDate.of(2027, 1, 1), false);
            when(serviceReportServicePort.findById(cerrado.getId(), ReadScope.unrestricted())).thenReturn(cerrado);

            assertThatThrownBy(() -> service.view(cerrado.getId(), ReadScope.unrestricted()))
                    .isInstanceOf(CalibrationNotApplicableException.class);
            verify(calibrationTemplateServicePort, never()).templateOf(any());
        }

        @Test
        @DisplayName("un borrador se juzga contra hoy, en la zona de la empresa")
        void borradorContraHoy() {
            // Es el 2 de enero en UTC y el 1 en Bogota: el certificado que vence el 1 todavia vale.
            ReflectionTestUtils.setField(service, "reloj",
                    Clock.fixed(Instant.parse("2026-01-02T03:00:00Z"), ZoneId.of("America/Bogota")));
            ServiceReport reporte = borrador();
            reporte.useCalibrationStandard(parametro, UnaPlantilla.UNIDAD, new CalibrationStandardCopy(UUID.randomUUID(),
                    UnaPlantilla.UNIDAD, false, LocalDate.of(2025, 12, 1), "Patron", null, "S-1", "CAL-1",
                    LocalDate.of(2026, 1, 1), null, null, null, null, null, null, new BigDecimal("0.3"),
                    new BigDecimal("2")));

            CalibrationView vista = service.view(reporte.getId(), ReadScope.unrestricted());

            assertThat(vista.evaluacion().parametros().getFirst().patrones()).singleElement()
                    .satisfies(patron -> assertThat(patron.vigente()).isTrue());
        }

        @Test
        @DisplayName("si hay un punto fuera del EMP y el resultado es operativo, lo dice entre lo que falta: completo es lo que el cierre acepta")
        void noConformeConOperativo() {
            ServiceReport reporte = borrador();
            reporte.recordConditions(new AmbientConditions(
                    new BigDecimal("20"), new BigDecimal("20.5"), new BigDecimal("55"), new BigDecimal("56"), null));
            reporte.useCalibrationStandard(parametro, UnaPlantilla.UNIDAD, new CalibrationStandardCopy(UUID.randomUUID(),
                    UnaPlantilla.UNIDAD, false, LocalDate.now(), "Patron", null, "S-1", "CAL-1",
                    LocalDate.now().plusYears(1), null, null, null, null, null, null, new BigDecimal("0.3"),
                    new BigDecimal("2")));
            // El EMP del primer punto es 0,5: leer 21,0 donde se esperaba 20 es un error de 1; los otros puntos, bien.
            reporte.recordCalibration(parametro, UnaPlantilla.UNIDAD, new BigDecimal("0.1"), List.of(
                    puntoConLecturas(CalibrationShape.EXACTITUD, 0, "21.0"),
                    puntoConLecturas(CalibrationShape.EXACTITUD, 1, "37.0"),
                    puntoConLecturas(CalibrationShape.POSICIONES, 0, "100.0"),
                    puntoConLecturas(CalibrationShape.POSICIONES, 1, "100.0"),
                    puntoConLecturas(CalibrationShape.REPETIBILIDAD, 0, "37.0", "37.0", "37.0")));
            reporte.fill(null, null, "Calibrado", null, ServiceResult.OPERATIVO);

            CalibrationView operativo = service.view(reporte.getId(), ReadScope.unrestricted());

            assertThat(operativo.evaluacion().hayNoConforme()).isTrue();
            assertThat(operativo.evaluacion().completo()).isFalse();
            assertThat(operativo.evaluacion().faltantes()).singleElement().asString().contains("operativo");

            reporte.fill(null, null, "Calibrado", null, ServiceResult.OPERATIVO_CON_RESTRICCIONES);

            assertThat(service.view(reporte.getId(), ReadScope.unrestricted()).evaluacion().completo()).isTrue();
        }

        private PointRecord puntoConLecturas(CalibrationShape forma, int posicion, String... valores) {
            List<PointReading> lecturas = new ArrayList<>();
            for (int i = 0; i < valores.length; i++) {
                lecturas.add(new PointReading(i + 1, new BigDecimal(valores[i])));
            }

            return new PointRecord(UnaPlantilla.punto(plantilla, 0, forma, posicion).id(), null, lecturas);
        }

        /** Un borrador con toda la calibración hecha, conforme, listo para cerrar. */
        private ServiceReport borradorCompleto() {
            ServiceReport reporte = borrador();
            IntakeCheck conforme = new IntakeCheck(IntakeState.CONFORME, null);
            reporte.recordIntake(conforme, conforme, List.of());
            reporte.recordConditions(new AmbientConditions(
                    new BigDecimal("20"), new BigDecimal("20.5"), new BigDecimal("55"), new BigDecimal("56"), null));
            reporte.useCalibrationStandard(parametro, UnaPlantilla.UNIDAD, new CalibrationStandardCopy(
                    UUID.fromString("00000000-0000-0000-0000-0000000000aa"), UnaPlantilla.UNIDAD, false,
                    LocalDate.now(reloj), "Patron", null, "S-1", "CAL-1", LocalDate.now(reloj).plusYears(1), null, null,
                    null, null, null, null, new BigDecimal("0.3"), new BigDecimal("2")));
            reporte.recordCalibration(parametro, UnaPlantilla.UNIDAD, new BigDecimal("0.1"), List.of(
                    puntoConLecturas(CalibrationShape.EXACTITUD, 0, "20.1"),
                    puntoConLecturas(CalibrationShape.EXACTITUD, 1, "37.0"),
                    puntoConLecturas(CalibrationShape.POSICIONES, 0, "100.0"),
                    puntoConLecturas(CalibrationShape.POSICIONES, 1, "100.0"),
                    puntoConLecturas(CalibrationShape.REPETIBILIDAD, 0, "37.0", "37.1", "37.2")));
            reporte.fill(null, null, "Calibrado", null, ServiceResult.OPERATIVO);

            return reporte;
        }

        /** Lo impreso del primer punto de exactitud, como lo responde la vista. */
        private PrintedPoint primerImpreso(CalibrationView vista) {
            return vista.evaluacion().parametros().getFirst().pruebas().getFirst().puntos().getFirst().impreso();
        }

        @Test
        @DisplayName("uno cerrado responde con lo que congelo su cierre aunque el calculo cambie despues, y un borrador"
                + " cambia con el (2026-12-11: congelar al cerrar)")
        void cerradoNoSeRecalcula() {
            ServiceReport abierto = borradorCompleto();
            ServiceReport cerrado = borradorCompleto();
            var base = UnDocumento.CUALQUIERA;
            var documento = new ReportDocument(base.version(), base.orden(), base.cliente(), base.equipo(),
                    base.verificaciones(), base.empresa(), base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(),
                    base.patrones(), fotografiador.of(plantilla));
            // Se cierra con el calculo de hoy: U = 2·√(0,15² + (0,1/√12)²) = 0,3055… → 0,31.
            cerrado.finish(UnDocumento.congeladoAlCerrar(documento, cerrado, LocalDate.now(reloj)),
                    LocalDateTime.now(reloj));
            assertThat(primerImpreso(service.view(cerrado.getId(), ReadScope.unrestricted())).uExpandida())
                    .hasToString("0.31");

            // Y el calculo cambia: k = 3 en vez de 2. Lo que se firmo no.
            try (MockedStatic<GumCalculator> otroCalculo = mockStatic(GumCalculator.class, invocacion -> {
                Object real = invocacion.callRealMethod();
                if (real instanceof PointResult r) {
                    return new PointResult(r.media(), r.error(), r.desviacion(), r.lecturas(), r.uRepetibilidad(),
                            r.uPatron(), r.uResolucion(), r.uResolucionEnCero(), r.uCombinada(),
                            r.uCombinada().multiply(BigDecimal.valueOf(3)), r.conforme(), r.marcado());
                }
                return real;
            })) {

                CalibrationView deCerrado = service.view(cerrado.getId(), ReadScope.unrestricted());
                CalibrationView deBorrador = service.view(abierto.getId(), ReadScope.unrestricted());

                assertThat(deCerrado.congelado()).isTrue();
                assertThat(primerImpreso(deCerrado).uExpandida()).hasToString("0.31");
                assertThat(primerImpreso(deCerrado).media()).hasToString("20.10");
                // 3·0,15275… = 0,4583… → 0,46: el borrador si se calcula con lo de hoy.
                assertThat(deBorrador.congelado()).isFalse();
                assertThat(primerImpreso(deBorrador).uExpandida()).hasToString("0.46");
            }
        }

        @Test
        @DisplayName("un reporte que no existe o queda fuera del alcance lo dice el servicio de reportes")
        void fueraDelAlcance() {
            UUID id = UUID.randomUUID();
            ReadScope alcance = ReadScope.unrestricted();
            when(serviceReportServicePort.findById(id, alcance)).thenThrow(new ServiceReportNotFoundException(id));

            assertThatThrownBy(() -> service.view(id, alcance)).isInstanceOf(ServiceReportNotFoundException.class);
        }
    }
}

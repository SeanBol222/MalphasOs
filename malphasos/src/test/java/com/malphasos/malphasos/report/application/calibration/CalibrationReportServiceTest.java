package com.malphasos.malphasos.report.application.calibration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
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
                    .hasMessageContaining("no es de calibracion");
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
                    .hasMessageContaining("verificacion");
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
            java.util.ArrayList<RecordCalibrationParameterCommand.Reading> lecturas = new java.util.ArrayList<>();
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
        @DisplayName("un punto sin lecturas o una tabla sin puntos se rechazan")
        void sinLecturas() {
            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                    new RecordCalibrationParameterCommand(reporte.getId(), parametro(), new BigDecimal("0.1"),
                            List.of(new RecordCalibrationParameterCommand.Point(puntoExactitud(0), null, List.of())))));
            assertThatIllegalArgumentException().isThrownBy(() -> service.recordParameter(
                    new RecordCalibrationParameterCommand(reporte.getId(), parametro(), new BigDecimal("0.1"), List.of())));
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
}

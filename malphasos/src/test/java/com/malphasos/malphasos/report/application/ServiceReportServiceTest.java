package com.malphasos.malphasos.report.application;

import com.malphasos.malphasos.report.application.ports.output.WorkOrderArchiveExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.company.application.ports.input.ServiceCompanyServicePort;
import com.malphasos.malphasos.company.domain.serviceCompany.ServiceCompany;
import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentTypeServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ModelServicePort;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.equipment.domain.equipment.Equipment;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationMode;
import com.malphasos.malphasos.equipment.domain.equipmentType.TypeVerification;
import com.malphasos.malphasos.equipment.domain.equipmentType.VerificationPoint;
import com.malphasos.malphasos.equipment.domain.magnitude.Magnitude;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.model.Model;
import com.malphasos.malphasos.equipment.domain.model.TechnicalSheet;
import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.application.ports.input.ServiceReportServicePort;
import com.malphasos.malphasos.report.application.model.ReportDocumentView;
import com.malphasos.malphasos.report.application.model.WorkOrderSummarySheet;
import com.malphasos.malphasos.report.application.ports.output.WorkOrderSchedulePdfPort;
import com.malphasos.malphasos.report.application.ports.output.WorkOrderSummaryPdfPort;
import com.malphasos.malphasos.shared.application.ports.output.DocumentImageStorePort;
import com.malphasos.malphasos.report.application.ports.output.ReportPdfPort;
import com.malphasos.malphasos.report.application.model.ReportArchive;
import com.malphasos.malphasos.report.application.model.ReportPdf;
import com.malphasos.malphasos.report.application.model.ReportSheet;
import com.malphasos.malphasos.report.application.ports.output.ServiceReportPersistencePort;
import com.malphasos.malphasos.report.application.services.serviceReport.ReportDocumentComposer;
import com.malphasos.malphasos.report.application.services.serviceReport.ServiceReportDrafts;
import com.malphasos.malphasos.report.application.services.serviceReport.ServiceReportService;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.FillServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.FinishServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.DiscardServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.MarkReportStepCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.ReplaceServiceReportCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordIntakeCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordVerificationCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RemoveReferenceStandardCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.ReceiptScope;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.SignReceiptCommand;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportReceiptSignedEvent;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.VerificationReadingCommand;
import com.malphasos.malphasos.report.domain.exception.ServiceReportNotFoundException;
import com.malphasos.malphasos.shared.domain.image.DocumentImage;
import com.malphasos.malphasos.report.domain.serviceReport.Handover;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeCheck;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeState;
import com.malphasos.malphasos.report.domain.serviceReport.ReportAccessory;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.equipment.application.ports.input.ProtocolServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.VerificationStandardsServicePort;
import com.malphasos.malphasos.equipment.domain.verificationStandards.VerificationStandards;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.UseReferenceStandardCommand;
import com.malphasos.malphasos.report.application.model.WorkOrderReportProgress;
import com.malphasos.malphasos.report.domain.serviceReport.UsedReferenceStandard;
import com.malphasos.malphasos.equipment.application.model.AssignedProtocolDetail;
import com.malphasos.malphasos.equipment.domain.protocol.Protocol;
import com.malphasos.malphasos.report.domain.serviceReport.ReportStep;
import com.malphasos.malphasos.report.domain.serviceReport.StepState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationReading;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderApprovalServicePort;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderServicePort;
import com.malphasos.malphasos.workorder.application.services.workOrder.commands.RemoveEquipmentFromWorkOrderCommand;
import com.malphasos.malphasos.workorder.domain.workOrder.ExecutionState;
import com.malphasos.malphasos.workorder.domain.workOrder.Periodicity;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import com.malphasos.malphasos.workorder.domain.exception.WorkOrderNotFoundException;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import com.malphasos.malphasos.client.application.ports.input.ClientDocumentContactsPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Spy;
import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.PrintableReport;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Las reglas cruzadas del reporte: las que exigen preguntar a la orden de trabajo o al catálogo de
 * equipos, y que por eso no caben ni en el esquema ni en el agregado.
 *
 * <p>Todas las consultas que una regla atraviesa van estubadas. Es la lección de
 * {@code EquipmentChainServiceTest}, donde una guarda pasó meses comparando {@code null} contra
 * {@code null} sin que Mockito estricto dijera nada: vigila los estubados que sobran, no las llamadas
 * sin estubar.
 */
@ExtendWith(MockitoExtension.class)
class ServiceReportServiceTest {

    private static final UUID ORDEN = UUID.randomUUID();
    private static final UUID EQUIPO = UUID.randomUUID();
    private static final UUID AREA = UUID.randomUUID();
    private static final UUID MODELO = UUID.randomUUID();
    private static final UUID EQUIPO_CATALOGO = UUID.randomUUID();
    private static final UUID TIPO = UUID.randomUUID();

    @Mock private ServiceReportPersistencePort serviceReportPersistencePort;
    @Mock private WorkOrderServicePort workOrderServicePort;
    @Mock private WorkOrderApprovalServicePort workOrderApprovalServicePort;
    @Mock private com.malphasos.malphasos.workorder.application.ports.input.WorkOrderStandardsServicePort workOrderStandardsServicePort;
    @Mock private ClientEquipmentServicePort clientEquipmentServicePort;
    @Mock private ModelServicePort modelServicePort;
    @Mock private EquipmentServicePort equipmentServicePort;
    @Mock private EquipmentTypeServicePort equipmentTypeServicePort;
    @Mock private EventDispatcherPort eventDispatcherPort;
    @Mock private ProtocolServicePort protocolServicePort;
    @Mock private ReferenceStandardServicePort referenceStandardServicePort;
    @Mock private VerificationStandardsServicePort verificationStandardsServicePort;
    @Mock private ReportDocumentComposer reportDocumentComposer;
    @Mock private DocumentImageStorePort documentImageStorePort;
    @Mock private ReportPdfPort reportPdfPort;
    @Mock private WorkOrderSummaryPdfPort workOrderSummaryPdfPort;
    @Mock private WorkOrderSchedulePdfPort workOrderSchedulePdfPort;
    @Mock private ServiceCompanyServicePort serviceCompanyServicePort;
    @Mock private ServiceReportDrafts serviceReportDrafts;
    @Mock private com.malphasos.malphasos.person.application.ports.input.PersonCommunicationPort personCommunicationPort;
    @Mock private com.malphasos.malphasos.client.application.ports.input.ClientServicePort clientServicePort;
    /** Sin estubar da vacío: un cerrado se pinta con lo que congeló. Ver el bloque de los contactos de hoy (V76). */
    @Mock private com.malphasos.malphasos.client.application.ports.input.ClientDocumentContactsPort clientDocumentContactsPort;

    /** El reloj de la aplicacion: Bogota, como en produccion. */
    @Spy Clock reloj = Clock.system(ZoneId.of("America/Bogota"));

    @InjectMocks private ServiceReportService service;

    // ---- Dobles de los otros modulos ----

    private static WorkOrder unaOrden(ExecutionState estado, boolean activa) {
        return unaOrden(ServiceType.PREVENTIVO, estado, activa);
    }

    private static WorkOrder unaOrden(ServiceType servicio, ExecutionState estado, boolean activa) {
        return WorkOrder.rehydrate(
                ORDEN,
                UUID.randomUUID(),
                UUID.randomUUID(),
                LocalDate.now(),
                Periodicity.ANUAL,
                servicio,
                estado,
                UUID.randomUUID(),
                activa);
    }

    /** La orden en la que todo se puede reportar: empezada y activa. */
    private static WorkOrder unaOrdenEnEjecucion() {
        return unaOrden(ExecutionState.EN_EJECUCION, true);
    }

    /**
     * Desde V50 toda escritura mira la orden del reporte: tiene que haber empezado. Por defecto lo está, y
     * con {@code lenient} porque las lecturas no la miran; las pruebas de esa regla la cambian.
     */
    @BeforeEach
    void laOrdenHaEmpezado() {
        lenient().when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted())).thenReturn(unaOrdenEnEjecucion());
    }

    private static final UUID ID_PRESION = UUID.randomUUID();
    private static final UUID ID_TEMPERATURA = UUID.randomUUID();

    private static final Magnitude PRESION =
            new Magnitude(ID_PRESION, "presion", "Presión", true);
    private static final MeasurementUnit MMHG = new MeasurementUnit(
            UUID.randomUUID(), ID_PRESION, "mmHg", "milímetro de mercurio", true);
    private static final Magnitude TEMPERATURA =
            new Magnitude(ID_TEMPERATURA, "temperatura", "Temperatura", true);
    private static final MeasurementUnit GRADOS = new MeasurementUnit(
            UUID.randomUUID(), ID_TEMPERATURA, "°C", "grado Celsius", true);

    /** Un tipo con una sola verificación, de presión, o sin ninguna si la modalidad llega nula. */
    private static EquipmentType unTipo(VerificationMode modalidad, List<VerificationPoint> puntos) {
        return tipoCon(modalidad == null
                ? List.of()
                : List.of(TypeVerification.of(PRESION, MMHG, modalidad, puntos)));
    }

    private static EquipmentType tipoCon(List<TypeVerification> verificaciones) {
        return EquipmentType.rehydrate(TIPO, "Tensiometro", "Definicion", "Cuidados", "Electronica",
                null, null, verificaciones, true);
    }

    /** La única verificación activa del tipo, que es a la que apuntan casi todas las lecturas. */
    private static TypeVerification laVerificacionDe(EquipmentType tipo) {
        return tipo.verificacionesActivas().getFirst();
    }

    /** Un patrón con el certificado vigente un año más: el que se usa cuando el patrón no es lo que se prueba. */
    private static final UsedReferenceStandard PATRON_VIGENTE = new UsedReferenceStandard(UUID.randomUUID(),
            "Juego de pesas", "Kern", "KF1-1", "CAL-1", LocalDate.now().plusYears(1));

    private static VerificationPoint unPunto(String valor) {
        return VerificationPoint.of(1, new BigDecimal(valor));
    }

    private static ServiceReport unReporte() {
        ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
        // Cerrar exige el ingreso desde el diseño único del informe; lo que se prueba aquí es lo demás.
        reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null),
                new IntakeCheck(IntakeState.CONFORME, null), List.of());
        reporte.pullEvents();

        return reporte;
    }

    /**
     * Estuba la cadena del catálogo hasta el tipo: unidad → modelo → equipo → tipo.
     *
     * <p>Son cuatro consultas y las cuatro hacen falta. Si alguna se dejara sin estubar, Mockito
     * devolvería {@code null} y la regla que se quiere probar lanzaría un
     * {@code NullPointerException} en vez de ejercerse.
     */
    private void estubarCadenaDelCatalogo(EquipmentType tipo) {
        when(clientEquipmentServicePort.findById(EQUIPO, ReadScope.unrestricted())).thenReturn(
                ClientEquipment.rehydrate(EQUIPO, "SN-1", MODELO, AREA, null, null, null, null, null, true));
        when(modelServicePort.findById(MODELO)).thenReturn(
                Model.rehydrate(MODELO, "IdeaPad 3", null, UUID.randomUUID(), EQUIPO_CATALOGO, TechnicalSheet.EMPTY, true));
        when(equipmentServicePort.findById(EQUIPO_CATALOGO)).thenReturn(
                Equipment.rehydrate(EQUIPO_CATALOGO, TIPO, UUID.randomUUID(), true));
        when(equipmentTypeServicePort.findById(TIPO)).thenReturn(tipo);
    }

    /** Lo que el catálogo admite para cada verificación del tipo (V60): estos patrones en esta, nada en las demás. */
    private void admitir(EquipmentType tipo, UUID idVerificacion, UUID... patrones) {
        when(verificationStandardsServicePort.standardsOf(tipo.getId())).thenReturn(
                tipo.verificacionesActivas().stream()
                        .map(v -> VerificationStandards.rehydrate(v.id(),
                                v.id().equals(idVerificacion) ? List.of(patrones) : List.<UUID>of()))
                        .toList());
    }

    /** Los protocolos del tipo del equipo, con la cadena del catálogo estubada hasta llegar a él. */
    private void estubarProtocolos(AssignedProtocolDetail... protocolos) {
        estubarCadenaDelCatalogo(unTipo(null, List.of()));
        when(protocolServicePort.protocolsOf(TIPO)).thenReturn(List.of(protocolos));
    }

    private void estubarGuardado() {
        when(serviceReportPersistencePort.save(any(ServiceReport.class)))
                .thenAnswer(llamada -> llamada.getArgument(0));
    }

    private void estubarReporte(ServiceReport reporte) {
        when(serviceReportPersistencePort.findById(reporte.getId())).thenReturn(Optional.of(reporte));
    }

    /**
     * La orden de un reporte que no es de {@link #ORDEN} —los de calibración de ejemplo traen la suya—: un cerrado
     * pregunta por ella para saber de qué cliente son los contactos de hoy (V76).
     */
    private void estubarLaOrdenDe(ServiceReport reporte) {
        lenient().when(workOrderServicePort.findById(reporte.getIdOrdenTrabajo(), ReadScope.unrestricted()))
                .thenReturn(unaOrdenEnEjecucion());
    }

    /**
     * Un reporte cuenta lo que se hizo (V50): desde que el borrador nace al añadir el equipo, aunque la
     * orden no haya empezado, la regla que se comprobaba al abrirlo pasa a <b>cada escritura</b>. Se prueban
     * todas, porque basta con que una se salte la comprobación para escribir en una orden sin empezar.
     */
    @Nested
    @DisplayName("Al escribir, la orden tiene que haber empezado")
    class LaOrdenHaDeHaberEmpezado {

        private List<org.assertj.core.api.ThrowableAssert.ThrowingCallable> todasLasEscrituras(UUID id) {
            return List.of(
                    () -> service.fill(new FillServiceReportCommand(id, null, null, "Limpieza", null, null, null,
                            ServiceResult.OPERATIVO)),
                    () -> service.recordVerification(new RecordVerificationCommand(id, List.of())),
                    () -> service.recordIntake(new RecordIntakeCommand(id, IntakeState.CONFORME, null,
                            IntakeState.CONFORME, null, List.of())),
                    () -> service.signReceipt(new SignReceiptCommand(id, "Ana", null, null, new byte[] {1}, ReceiptScope.REPORTE)),
                    () -> service.useReferenceStandard(new UseReferenceStandardCommand(id, UUID.randomUUID(),
                            UUID.randomUUID())),
                    () -> service.removeReferenceStandard(new RemoveReferenceStandardCommand(id, UUID.randomUUID(),
                            UUID.randomUUID())),
                    () -> service.markStep(new MarkReportStepCommand(id, UUID.randomUUID(), StepState.HECHO, null)),
                    () -> service.finish(new FinishServiceReportCommand(id)));
        }

        @Test
        @DisplayName("ninguna de las ocho escrituras entra en un borrador de una orden sin empezar")
        void ningunaSinEmpezar() {
            ServiceReport borrador = unReporte();
            estubarReporte(borrador);
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ExecutionState.CREADA, true));

            for (var escritura : todasLasEscrituras(borrador.getId())) {
                assertThatIllegalStateException().isThrownBy(escritura).withMessageContaining("no ha empezado");
            }
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("ni en una de una orden cancelada")
        void ningunaCancelada() {
            ServiceReport borrador = unReporte();
            estubarReporte(borrador);
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ExecutionState.EN_EJECUCION, false));

            for (var escritura : todasLasEscrituras(borrador.getId())) {
                assertThatIllegalStateException().isThrownBy(escritura).withMessageContaining("cancelada");
            }
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("una orden ya ejecutada si admite escribir: el sustituto de un cerrado se rellena despues")
        void ejecutadaAdmite() {
            ServiceReport borrador = unReporte();
            estubarReporte(borrador);
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ExecutionState.EJECUTADA, true));
            estubarGuardado();

            assertThatCode(() -> service.fill(new FillServiceReportCommand(borrador.getId(), null, null, "Limpieza",
                            null, null, null, ServiceResult.OPERATIVO)))
                    .doesNotThrowAnyException();
        }
    }

    /** Sustituir un reporte cerrado: retirarlo y abrir el borrador del mismo equipo en un paso (V50). */
    @Nested
    @DisplayName("Al sustituir un reporte cerrado")
    class AlSustituir {

        private ServiceReport unCerrado() {
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Limpieza", null, null, null, ServiceResult.OPERATIVO);
            reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.now());
            reporte.pullEvents();
            estubarReporte(reporte);
            return reporte;
        }

        @Test
        @DisplayName("retira el cerrado y abre el borrador del mismo equipo, con el tipo de servicio de la orden")
        void retiraYAbre() {
            ServiceReport cerrado = unCerrado();
            ServiceReport borrador = ServiceReport.open(ORDEN, EQUIPO);
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ServiceType.CORRECTIVO, ExecutionState.EJECUTADA, true));
            estubarGuardado();
            when(serviceReportDrafts.open(ORDEN, ServiceType.CORRECTIVO, EQUIPO, java.util.Set.of())).thenReturn(borrador);

            assertThat(service.replace(new ReplaceServiceReportCommand(cerrado.getId()))).isSameAs(borrador);

            // Retirado y guardado antes de abrir el borrador: si no, el indice unico parcial veria dos activos.
            var orden = org.mockito.Mockito.inOrder(serviceReportPersistencePort, serviceReportDrafts);
            orden.verify(serviceReportPersistencePort).save(cerrado);
            orden.verify(serviceReportDrafts).open(ORDEN, ServiceType.CORRECTIVO, EQUIPO, java.util.Set.of());
            assertThat(cerrado.isEstadoActivo()).isFalse();
            // V54: el supervisor aprobó un documento que ya no es el mismo.
            verify(workOrderApprovalServicePort).withdraw(ORDEN);
        }

        @Test
        @DisplayName("el borrador nuevo recibe los patrones que la orden lleva hoy para el tipo del equipo (V60)")
        void elSustitutoRecibeLosDeLaOrden() {
            ServiceReport cerrado = unCerrado();
            ServiceReport borrador = ServiceReport.open(ORDEN, EQUIPO);
            java.util.Set<UUID> deLaOrden = java.util.Set.of(PATRON_VIGENTE.id());
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ServiceType.PREVENTIVO, ExecutionState.EN_EJECUCION, true));
            estubarGuardado();
            when(workOrderStandardsServicePort.standardsForEquipment(ORDEN, EQUIPO)).thenReturn(deLaOrden);
            when(serviceReportDrafts.open(ORDEN, ServiceType.PREVENTIVO, EQUIPO, deLaOrden)).thenReturn(borrador);

            assertThat(service.replace(new ReplaceServiceReportCommand(cerrado.getId()))).isSameAs(borrador);
        }

        @Test
        @DisplayName("un borrador no se sustituye: se corrige escribiendo en el")
        void borradorNo() {
            ServiceReport borrador = unReporte();
            estubarReporte(borrador);

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.replace(new ReplaceServiceReportCommand(borrador.getId())))
                    .withMessageContaining("borrador");
            verify(serviceReportDrafts, never()).open(any(), any(), any(), any());
            verify(serviceReportPersistencePort, never()).save(any());
            verify(workOrderApprovalServicePort, never()).withdraw(any());
        }

        @Test
        @DisplayName("ni uno ya retirado, ni uno de una orden cancelada")
        void retiradoOCanceladaNo() {
            ServiceReport retirado = unCerrado();
            retirado.deactivate();

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.replace(new ReplaceServiceReportCommand(retirado.getId())))
                    .withMessageContaining("retirado");

            ServiceReport cerrado = unCerrado();
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ExecutionState.EJECUTADA, false));

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.replace(new ReplaceServiceReportCommand(cerrado.getId())))
                    .withMessageContaining("cancelada");
            verify(serviceReportDrafts, never()).open(any(), any(), any(), any());
        }
    }

    /** Retirar un borrador es sacar su equipo de la orden (V50); un cerrado no se retira. */
    @Nested
    @DisplayName("Al retirar un reporte")
    class AlRetirar {

        @Test
        @DisplayName("un borrador sale con su equipo: lo hace el servicio de ordenes, con su regla")
        void borradorSacaElEquipo() {
            ServiceReport borrador = unReporte();
            estubarReporte(borrador);

            service.discard(new DiscardServiceReportCommand(borrador.getId()));

            verify(workOrderServicePort).removeEquipment(new RemoveEquipmentFromWorkOrderCommand(ORDEN, EQUIPO));
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("un cerrado no se retira, se sustituye")
        void cerradoNo() {
            ServiceReport cerrado = unReporte();
            cerrado.fill(null, null, "Limpieza", null, null, null, ServiceResult.OPERATIVO);
            cerrado.finish(UnDocumento.CUALQUIERA, LocalDateTime.now());
            estubarReporte(cerrado);

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.discard(new DiscardServiceReportCommand(cerrado.getId())))
                    .withMessageContaining("se sustituye");
            verify(workOrderServicePort, never()).removeEquipment(any());
        }

        @Test
        @DisplayName("retirar uno ya retirado no hace nada")
        void retiradoNoHaceNada() {
            ServiceReport retirado = unReporte();
            retirado.deactivate();
            estubarReporte(retirado);

            service.discard(new DiscardServiceReportCommand(retirado.getId()));

            verify(workOrderServicePort, never()).removeEquipment(any());
        }
    }

    @Nested
    @DisplayName("Al registrar la verificacion")
    class AlVerificar {

        private static final UUID PUNTO_AJENO = UUID.randomUUID();

        @Test
        @DisplayName("un borrador dice sus pasos, verificaciones y patrones leyendo hoy el catalogo (V51)")
        void elCatalogoDeUnBorrador() {
            // Desde V51 la lectura no copia la unidad ni la tolerancia: un borrador las lee del tipo, por el
            // compositor, que es el mismo que las congela al cerrar.
            ServiceReport reporte = unReporte();
            EquipmentType tipo = unTipo(VerificationMode.PATRON_EQUIPO_VARIABLE, List.of());
            estubarCadenaDelCatalogo(tipo);
            com.malphasos.malphasos.report.application.model.ReportCatalog vivo =
                    new com.malphasos.malphasos.report.application.model.ReportCatalog(List.of(), List.of(), List.of());
            when(reportDocumentComposer.catalogWithoutSnapshot(eq(reporte), eq(tipo), any(), any())).thenReturn(vivo);

            assertThat(service.catalogOf(reporte)).isSameAs(vivo);
        }

        @Test
        @DisplayName("uno cerrado lo dice su documento, sin tocar el catalogo: la tolerancia de hoy no lo cambia")
        void elCatalogoDeUnCerrado() {
            UUID verificacion = UUID.randomUUID();
            ReportDocument base = UnDocumento.CUALQUIERA;
            ReportDocument documento = new ReportDocument(base.version(), base.orden(), base.cliente(), base.equipo(),
                    List.of(new ReportDocument.Verificacion(verificacion, "Presión", "mmHg", 1, new BigDecimal("0.5"),
                            List.of())),
                    null, null, null, List.of(), List.of());
            ServiceReport cerrado = ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.FINALIZADO,
                    null, null, "Limpieza", null, null, null, List.of(), null, null, List.of(), null,
                    ServiceResult.OPERATIVO, java.time.LocalDateTime.of(2026, 10, 1, 9, 0), List.of(), List.of(), true,
                    documento, false);

            assertThat(service.catalogOf(cerrado).verificacion(verificacion)).get()
                    .extracting(ReportDocument.Verificacion::tolerancia).isEqualTo(new BigDecimal("0.5"));
            verify(reportDocumentComposer, never()).catalogWithoutSnapshot(any(), any(), any(), any());
            verify(clientEquipmentServicePort, never()).findById(any(), any());
        }

        @Test
        @DisplayName("acepta la lectura de cada punto, tambien de dos puntos con el mismo valor (V74)")
        void aceptaLasLecturasDelPunto() {
            ServiceReport reporte = unReporte();
            VerificationPoint punto = unPunto("50");
            VerificationPoint otroCincuenta = unPunto("50");
            EquipmentType tipo = unTipo(VerificationMode.PATRON_CONSTANTE, List.of(punto, otroCincuenta));
            UUID verificacion = laVerificacionDe(tipo).id();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            estubarGuardado();

            // Hasta V74 esto eran dos lecturas en el mismo punto, secuencia 1 y 2. Ahora son dos puntos.
            service.recordVerification(new RecordVerificationCommand(reporte.getId(), List.of(
                    new VerificationReadingCommand(
                            verificacion, punto.id(), 1, new BigDecimal("50"), new BigDecimal("50.2")),
                    new VerificationReadingCommand(
                            verificacion, otroCincuenta.id(), 1, new BigDecimal("50"), new BigDecimal("49.8")))));

            assertThat(reporte.lecturasActivas()).hasSize(2);
            // La unidad no viaja en el comando ni en la lectura (V51): es la de la verificacion.
            assertThat(reporte.lecturasActivas()).extracting(VerificationReading::idVerificacion)
                    .containsOnly(verificacion);
        }

        @Test
        @DisplayName("un tipo con dos magnitudes acepta lecturas de cada una, con su propia unidad")
        void aceptaDosMagnitudes() {
            // El caso que el modelo anterior no sabia expresar: con una sola modalidad y una sola
            // cantidad por tipo, las lecturas de temperatura y de presion eran indistinguibles.
            ServiceReport reporte = unReporte();
            VerificationPoint mmhg = unPunto("50");
            VerificationPoint celsius = unPunto("37");
            EquipmentType tipo = tipoCon(List.of(
                    TypeVerification.of(PRESION, MMHG, VerificationMode.PATRON_CONSTANTE,
                            List.of(mmhg)),
                    TypeVerification.of(TEMPERATURA, GRADOS, VerificationMode.EQUIPO_CONSTANTE,
                            List.of(celsius))));
            UUID dePresion = tipo.verificacionesActivas().getFirst().id();
            UUID deTemperatura = tipo.verificacionesActivas().get(1).id();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            estubarGuardado();

            service.recordVerification(new RecordVerificationCommand(reporte.getId(), List.of(
                    new VerificationReadingCommand(
                            dePresion, mmhg.id(), 1, new BigDecimal("50"), new BigDecimal("50.2")),
                    new VerificationReadingCommand(
                            deTemperatura, celsius.id(), 1, new BigDecimal("37"), new BigDecimal("36.8")))));

            assertThat(reporte.lecturasActivas()).extracting(VerificationReading::idVerificacion)
                    .containsExactlyInAnyOrder(dePresion, deTemperatura);
        }

        @Test
        @DisplayName("un tipo que no se verifica no admite lecturas")
        void rechazaUnTipoQueNoSeVerifica() {
            ServiceReport reporte = unReporte();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(unTipo(null, List.of()));

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordVerification(
                            new RecordVerificationCommand(reporte.getId(), List.of(
                                    new VerificationReadingCommand(
                                            UUID.randomUUID(), null, 1, BigDecimal.ONE, BigDecimal.TWO)))))
                    .withMessageContaining("no se verifica");
        }

        @Test
        @DisplayName("una verificacion que no es de ese tipo se rechaza")
        void rechazaUnaVerificacionAjena() {
            // La foranea de dato_verificacion comprueba que la verificacion exista y que el punto sea
            // suyo, pero no que sea del tipo del equipo reportado: son cuatro saltos desde
            // equipo_cliente hasta tipo_equipo. Eso sigue siendo del servicio.
            ServiceReport reporte = unReporte();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(
                    unTipo(VerificationMode.PATRON_CONSTANTE, List.of(unPunto("50"))));

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordVerification(
                            new RecordVerificationCommand(reporte.getId(), List.of(
                                    new VerificationReadingCommand(
                                            UUID.randomUUID(), null, 1, BigDecimal.ONE, BigDecimal.TWO)))))
                    .withMessageContaining("no es una verificacion activa");
        }

        @Test
        @DisplayName("una lectura sin verificacion se rechaza")
        void exigeLaVerificacion() {
            ServiceReport reporte = unReporte();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(
                    unTipo(VerificationMode.PATRON_CONSTANTE, List.of(unPunto("50"))));

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordVerification(
                            new RecordVerificationCommand(reporte.getId(), List.of(
                                    new VerificationReadingCommand(
                                            null, null, 1, BigDecimal.ONE, BigDecimal.TWO)))))
                    .withMessageContaining("declara a cual pertenece");
        }

        @Test
        @DisplayName("un punto que no es de esa verificacion se rechaza")
        void rechazaUnPuntoAjeno() {
            ServiceReport reporte = unReporte();
            EquipmentType tipo = unTipo(VerificationMode.PATRON_CONSTANTE, List.of(unPunto("50")));
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordVerification(
                            new RecordVerificationCommand(reporte.getId(), List.of(
                                    new VerificationReadingCommand(laVerificacionDe(tipo).id(),
                                            PUNTO_AJENO, 1, BigDecimal.ONE, BigDecimal.TWO)))))
                    .withMessageContaining("no es un punto activo");
        }

        @Test
        @DisplayName("el punto de OTRA verificacion del mismo tipo tampoco vale")
        void rechazaElPuntoDeLaOtraMagnitud() {
            // Con el modelo anterior esto era imposible de detectar: los puntos colgaban del aparato
            // entero, de modo que un punto de temperatura era un punto valido para una lectura de
            // presion y el reporte salia impreso con el valor en la columna equivocada.
            ServiceReport reporte = unReporte();
            VerificationPoint mmhg = unPunto("50");
            VerificationPoint celsius = unPunto("37");
            EquipmentType tipo = tipoCon(List.of(
                    TypeVerification.of(PRESION, MMHG, VerificationMode.PATRON_CONSTANTE,
                            List.of(mmhg)),
                    TypeVerification.of(TEMPERATURA, GRADOS, VerificationMode.EQUIPO_CONSTANTE,
                            List.of(celsius))));
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordVerification(
                            new RecordVerificationCommand(reporte.getId(), List.of(
                                    new VerificationReadingCommand(
                                            tipo.verificacionesActivas().getFirst().id(),
                                            celsius.id(), 1, BigDecimal.ONE, BigDecimal.TWO)))))
                    .withMessageContaining("no es un punto activo");
        }

        @Test
        @DisplayName("un punto retirado tampoco vale para una lectura nueva")
        void rechazaUnPuntoRetirado() {
            ServiceReport reporte = unReporte();
            VerificationPoint retirado = unPunto("50").deactivated();
            // rehydrate y no of: of exige al menos un punto ACTIVO con modalidad constante, que es
            // justamente la regla que impide construir este estado por la puerta principal. Leer de la
            // base no valida, y es lo que permite montar la fila que ya existe y hay que rechazar.
            EquipmentType tipo = tipoCon(List.of(TypeVerification.rehydrate(UUID.randomUUID(),
                    PRESION, MMHG, VerificationMode.PATRON_CONSTANTE, List.of(retirado), true)));
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordVerification(
                    new RecordVerificationCommand(reporte.getId(), List.of(
                            new VerificationReadingCommand(laVerificacionDe(tipo).id(),
                                    retirado.id(), 1, BigDecimal.ONE, BigDecimal.TWO)))));
        }

        @Test
        @DisplayName("una verificacion retirada no vale para una lectura nueva")
        void rechazaUnaVerificacionRetirada() {
            // Los reportes viejos siguen apuntando a ella para poder imprimirse, pero un reporte nuevo
            // no se llena contra una configuracion que ya no esta vigente.
            ServiceReport reporte = unReporte();
            TypeVerification retirada = TypeVerification.rehydrate(UUID.randomUUID(), PRESION, MMHG,
                    VerificationMode.PATRON_CONSTANTE, List.of(unPunto("50")), false);
            EquipmentType tipo = tipoCon(List.of(retirada,
                    TypeVerification.of(TEMPERATURA, GRADOS, VerificationMode.EQUIPO_CONSTANTE,
                            List.of(unPunto("37")))));
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordVerification(
                            new RecordVerificationCommand(reporte.getId(), List.of(
                                    new VerificationReadingCommand(retirada.id(),
                                            retirada.puntos().getFirst().id(), 1,
                                            BigDecimal.ONE, BigDecimal.TWO)))))
                    .withMessageContaining("no es una verificacion activa");
        }

        @Test
        @DisplayName("con modalidad constante toda lectura declara su punto")
        void exigeElPuntoConModalidadConstante() {
            ServiceReport reporte = unReporte();
            EquipmentType tipo = unTipo(VerificationMode.EQUIPO_CONSTANTE, List.of(unPunto("50")));
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordVerification(
                            new RecordVerificationCommand(reporte.getId(), List.of(
                                    new VerificationReadingCommand(laVerificacionDe(tipo).id(),
                                            null, 1, BigDecimal.ONE, BigDecimal.TWO)))))
                    .withMessageContaining("declara en cual se tomo");
        }

        @Test
        @DisplayName("en un punto se toma una sola lectura: la numero 2 se rechaza (V74)")
        void rechazaUnaSegundaLecturaEnElPunto() {
            // Hasta V74 la verificacion declaraba cuantas (cantidadDatos) y se rechazaba la que pasara.
            // El oximetro tenia 2, y la secuencia 2 era el segundo 98, que ahora es otro punto.
            ServiceReport reporte = unReporte();
            VerificationPoint punto = unPunto("50");
            EquipmentType tipo = unTipo(VerificationMode.PATRON_CONSTANTE, List.of(punto));
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);

            for (int secuencia : new int[] {2, 3}) {
                assertThatIllegalArgumentException().isThrownBy(() -> service.recordVerification(
                                new RecordVerificationCommand(reporte.getId(), List.of(
                                        new VerificationReadingCommand(laVerificacionDe(tipo).id(),
                                                punto.id(), secuencia, BigDecimal.ONE, BigDecimal.TWO)))))
                        .withMessageContaining("una sola lectura")
                        .withMessageContaining("la numero " + secuencia);
            }
            assertThat(reporte.lecturasActivas()).isEmpty();
        }

        @Test
        @DisplayName("por tomas la secuencia sigue numerando las que se hicieron")
        void porTomasLaSecuenciaSigueLibre() {
            // La regla de una lectura es de los puntos: una verificacion por tomas no tiene ninguno.
            ServiceReport reporte = unReporte();
            EquipmentType tipo = unTipo(VerificationMode.PATRON_EQUIPO_VARIABLE, List.of());
            UUID verificacion = laVerificacionDe(tipo).id();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            estubarGuardado();

            service.recordVerification(new RecordVerificationCommand(reporte.getId(), List.of(
                    new VerificationReadingCommand(verificacion, null, 1, BigDecimal.ONE, BigDecimal.ONE),
                    new VerificationReadingCommand(verificacion, null, 2, BigDecimal.TWO, BigDecimal.TWO),
                    new VerificationReadingCommand(verificacion, null, 3, BigDecimal.TEN, BigDecimal.TEN))));

            assertThat(reporte.lecturasActivas()).extracting(VerificationReading::secuencia)
                    .containsExactlyInAnyOrder(1, 2, 3);
        }

        @Test
        @DisplayName("con patron y equipo variables no hay punto, y la unidad sale igualmente del tipo")
        void conModalidadVariableNoHayPunto() {
            ServiceReport reporte = unReporte();
            EquipmentType tipo = unTipo(VerificationMode.PATRON_EQUIPO_VARIABLE, List.of());
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            estubarGuardado();

            service.recordVerification(new RecordVerificationCommand(reporte.getId(), List.of(
                    new VerificationReadingCommand(laVerificacionDe(tipo).id(), null, 1,
                            new BigDecimal("1"), new BigDecimal("1.1")))));

            assertThat(reporte.lecturasActivas()).hasSize(1);
            assertThat(reporte.lecturasActivas().getFirst().idPuntoVerificacion()).isNull();
        }

        @Test
        @DisplayName("con patron y equipo variables, declarar un punto es un error")
        void conModalidadVariableElPuntoSobra() {
            ServiceReport reporte = unReporte();
            EquipmentType tipo = unTipo(VerificationMode.PATRON_EQUIPO_VARIABLE, List.of());
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);

            assertThatIllegalArgumentException().isThrownBy(() -> service.recordVerification(
                            new RecordVerificationCommand(reporte.getId(), List.of(
                                    new VerificationReadingCommand(laVerificacionDe(tipo).id(),
                                            UUID.randomUUID(), 1, BigDecimal.ONE, BigDecimal.TWO)))))
                    .withMessageContaining("no tiene puntos");
        }

        @Test
        @DisplayName("un reporte que no existe da 'no existe' y no toca el catalogo")
        void reporteInexistente() {
            UUID inventado = UUID.randomUUID();
            when(serviceReportPersistencePort.findById(inventado)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.recordVerification(
                            new RecordVerificationCommand(inventado, List.of())))
                    .isInstanceOf(ServiceReportNotFoundException.class);
            verify(equipmentTypeServicePort, never()).findById(any());
        }
    }

    @Nested
    @DisplayName("Al cerrar")
    class AlCerrar {

        /**
         * El cierre consultaba la orden para saber si era un correctivo (2026-10-14 al 2026-10-27). Ya
         * no la necesita; el estubado se queda lenient para las pruebas que la consultan por otra razón.
         */
        @org.junit.jupiter.api.BeforeEach
        void laOrdenEsPreventiva() {
            lenient().when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrdenEnEjecucion());
            // Cerrar congela el informe (2026-10-17): lo que se congela lo prueba su propia sección.
            // Desde V51 el cierre comprueba el vencimiento de cada patrón en el documento: lleva el vigente.
            lenient().when(reportDocumentComposer.compose(any(), any())).thenAnswer(llamada -> {
                ServiceReport aCerrar = llamada.getArgument(0);
                ReportDocument base = UnDocumento.CUALQUIERA;
                return new ReportDocumentComposer.Composed(new ReportDocument(base.version(), base.orden(),
                        base.cliente(), base.equipo(), base.verificaciones(), base.empresa(), base.ingeniero(),
                        base.huellaFirmaIngeniero(), base.pasos(),
                        aCerrar.patronesActivos().stream()
                                .map(usado -> new ReportDocument.Patron(usado.idVerificacion(), PATRON_VIGENTE))
                                .toList()),
                        null, null);
            });
        }

        private ServiceReport unReporteSinVerificacion() {
            EquipmentType tipo = unTipo(null, List.of());
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Cambio de fusible", null, ServiceResult.OPERATIVO);
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            return reporte;
        }

        @Test
        @DisplayName("un correctivo sin falla ni diagnostico se cierra: desde el 2026-10-27 no se exigen")
        void correctivoSinFalla() {
            // Los exigia desde el 2026-10-14; el usuario los quito para no frenar el cierre.
            ServiceReport reporte = unReporteSinVerificacion();
            lenient().when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ServiceType.CORRECTIVO, ExecutionState.EN_EJECUCION, true));
            estubarGuardado();

            service.finish(new FinishServiceReportCommand(reporte.getId()));

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
        }

        @Test
        @DisplayName("un preventivo sin falla ni diagnostico se cierra: eso es de un correctivo")
        void preventivoSinFalla() {
            ServiceReport reporte = unReporteSinVerificacion();
            estubarGuardado();

            service.finish(new FinishServiceReportCommand(reporte.getId()));

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
        }

        @Test
        @DisplayName("el momento del cierre de un reporte de verificacion es el del reloj de la aplicacion, en Bogota")
        void elCierreSeSellaEnLaZonaDeLaEmpresa() {
            // 2026-01-02 03:00 UTC es el 1 de enero a las 22:00 en Bogota: el servidor puede estar en UTC.
            org.springframework.test.util.ReflectionTestUtils.setField(service, "reloj",
                    Clock.fixed(java.time.Instant.parse("2026-01-02T03:00:00Z"), ZoneId.of("America/Bogota")));
            ServiceReport reporte = unReporteSinVerificacion();
            estubarGuardado();

            service.finish(new FinishServiceReportCommand(reporte.getId()));

            assertThat(reporte.getFinalizado()).isEqualTo(LocalDateTime.of(2026, 1, 1, 22, 0));
        }

        @Test
        @DisplayName("cierra cuando cada punto tiene su lectura: 85, 95, 98 y 98 piden cuatro (V74)")
        void cierraConLaVerificacionCompleta() {
            List<VerificationPoint> puntos = Stream.of("85", "95", "98", "98").map(v -> unPunto(v)).toList();
            EquipmentType tipo = unTipo(VerificationMode.PATRON_CONSTANTE, puntos);
            UUID verificacion = laVerificacionDe(tipo).id();
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            reporte.recordVerification(puntos.stream()
                    .map(punto -> VerificationReading.of(verificacion, punto.id(), 1, punto.valor(), punto.valor()))
                    .toList());
            reporte.useReferenceStandard(verificacion, PATRON_VIGENTE.id());
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            estubarGuardado();

            service.finish(new FinishServiceReportCommand(reporte.getId()));

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
        }

        @Test
        @DisplayName("no cierra si al segundo 98 le falta su lectura: la del primero no lo cubre (V74)")
        void noCierraConLaVerificacionIncompleta() {
            // Por identificador y no por valor: con el valor, la lectura del primer 98 contaria por los dos.
            // Hasta V74 esta prueba era «dos de tres lecturas en el punto no valen».
            List<VerificationPoint> puntos = Stream.of("85", "95", "98", "98").map(v -> unPunto(v)).toList();
            EquipmentType tipo = unTipo(VerificationMode.PATRON_CONSTANTE, puntos);
            UUID verificacion = laVerificacionDe(tipo).id();
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            reporte.recordVerification(puntos.subList(0, 3).stream()
                    .map(punto -> VerificationReading.of(verificacion, punto.id(), 1, punto.valor(), punto.valor()))
                    .toList());
            reporte.useReferenceStandard(verificacion, PATRON_VIGENTE.id());
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.finish(new FinishServiceReportCommand(reporte.getId())))
                    .withMessageContaining("El punto 98 mmHg (posicion 4)")
                    .withMessageContaining("no tiene lectura");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
        }

        @Test
        @DisplayName("no cierra si falta entero un punto de los declarados")
        void noCierraSiFaltaUnPunto() {
            VerificationPoint uno = unPunto("50");
            VerificationPoint otro = unPunto("150");
            EquipmentType tipo = unTipo(VerificationMode.PATRON_CONSTANTE, List.of(uno, otro));
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            reporte.recordVerification(List.of(
                    VerificationReading.of(laVerificacionDe(tipo).id(), uno.id(), 1,
                            new BigDecimal("50"), new BigDecimal("50.2"))));
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.finish(new FinishServiceReportCommand(reporte.getId())))
                    .withMessageContaining("150");
        }

        @Test
        @DisplayName("con dos magnitudes, no cierra si falta entera la verificacion de una")
        void noCierraSiFaltaUnaMagnitudEntera() {
            // ESTA ES LA QUE FALTABA, y lo destapo una mutacion el 2026-10-04: quitar el filtro por
            // verificacion de requireCompleteVerification -- de modo que las lecturas de temperatura
            // contaran como lecturas de humedad -- dejaba la bateria entera en verde, 842 pruebas y
            // cero fallos. Ninguna prueba de cierre tenia DOS verificaciones, asi que separar o no
            // separar daba el mismo resultado en todas.
            //
            // El caso es el termohigrometro con las dos magnitudes variables: con el filtro quitado,
            // una sola lectura de presion satisfacia tambien a la de temperatura y el reporte se
            // cerraba diciendo que se habia verificado algo que nadie midio.
            VerificationPoint dePresion = unPunto("50");
            VerificationPoint deTemperatura = unPunto("37");
            EquipmentType tipo = tipoCon(List.of(
                    TypeVerification.of(PRESION, MMHG, VerificationMode.PATRON_CONSTANTE,
                            List.of(dePresion)),
                    TypeVerification.of(TEMPERATURA, GRADOS, VerificationMode.EQUIPO_CONSTANTE,
                            List.of(deTemperatura))));
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            // Solo las de presion. Las de temperatura no se tomaron.
            reporte.recordVerification(List.of(VerificationReading.of(
                    tipo.verificacionesActivas().getFirst().id(), dePresion.id(), 1,
                    new BigDecimal("50"), new BigDecimal("50.2"))));
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.finish(new FinishServiceReportCommand(reporte.getId())))
                    .withMessageContaining("Temperatura");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
        }

        @Test
        @DisplayName("con dos magnitudes VARIABLES, no cierra con lecturas de una sola")
        void noCierraConUnaSolaMagnitudVariableMedida() {
            // ESTE ES EL CASO QUE DE VERDAD DISTINGUE, y la primera prueba que escribi para esto no lo
            // tocaba: con modalidad CONSTANTE el identificador del punto ya separa las lecturas de una
            // magnitud de las de otra, asi que quitar el filtro por verificacion no cambiaba el
            // resultado. La mutacion siguio viva y lo dijo.
            //
            // Sin puntos no hay nada que discrimine: la comprobacion es «esta verificacion tiene al
            // menos una lectura», y sin filtrar por verificacion la lectura de presion satisface
            // tambien a la de temperatura. El reporte se cerraria afirmando que se verifico una
            // magnitud que nadie midio.
            EquipmentType tipo = tipoCon(List.of(
                    TypeVerification.of(PRESION, MMHG, VerificationMode.PATRON_EQUIPO_VARIABLE, List.of()),
                    TypeVerification.of(TEMPERATURA, GRADOS, VerificationMode.PATRON_EQUIPO_VARIABLE, List.of())));
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Barrido", null, ServiceResult.OPERATIVO);
            // Solo la de presion.
            reporte.recordVerification(List.of(VerificationReading.of(
                    tipo.verificacionesActivas().getFirst().id(), null, 1,
                    new BigDecimal("1"), new BigDecimal("1.1"))));
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.finish(new FinishServiceReportCommand(reporte.getId())))
                    .withMessageContaining("Temperatura");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
        }

        @Test
        @DisplayName("con dos magnitudes variables, una lectura de cada una si cierra")
        void cierraConUnaLecturaDeCadaMagnitudVariable() {
            // La contraparte: con patron y equipo variables basta una lectura POR VERIFICACION, no una
            // en total. Sin esta, la prueba de arriba se podria satisfacer exigiendo demasiado.
            EquipmentType tipo = tipoCon(List.of(
                    TypeVerification.of(PRESION, MMHG, VerificationMode.PATRON_EQUIPO_VARIABLE, List.of()),
                    TypeVerification.of(TEMPERATURA, GRADOS, VerificationMode.PATRON_EQUIPO_VARIABLE, List.of())));
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Barrido", null, ServiceResult.OPERATIVO);
            reporte.recordVerification(List.of(
                    VerificationReading.of(tipo.verificacionesActivas().getFirst().id(), null, 1,
                            new BigDecimal("1"), new BigDecimal("1.1")),
                    VerificationReading.of(tipo.verificacionesActivas().get(1).id(), null, 1,
                            new BigDecimal("37"), new BigDecimal("36.8"))));
            reporte.useReferenceStandard(tipo.verificacionesActivas().getFirst().id(), PATRON_VIGENTE.id());
            reporte.useReferenceStandard(tipo.verificacionesActivas().get(1).id(), PATRON_VIGENTE.id());
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            estubarGuardado();

            assertThatCode(() -> service.finish(new FinishServiceReportCommand(reporte.getId())))
                    .doesNotThrowAnyException();
            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
        }

        @Test
        @DisplayName("un equipo fuera de servicio se cierra sin lecturas: no se le puede medir nada")
        void unEquipoFueraDeServicioSeCierraSinLecturas() {
            // No es una concesion: a un equipo que no enciende no se le toma una lectura, y exigirlas
            // obligaria a inventarselas para poder cerrar el reporte que dice que esta averiado.
            ServiceReport reporte = unReporte();
            reporte.fill("No enciende", "Fuente quemada", "Se retira para taller", null,
                    ServiceResult.FUERA_DE_SERVICIO);
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(
                    unTipo(VerificationMode.PATRON_CONSTANTE, List.of(unPunto("50"))));
            estubarGuardado();

            service.finish(new FinishServiceReportCommand(reporte.getId()));

            assertThat(reporte.getEstado()).isEqualTo(ReportState.FINALIZADO);
            assertThat(reporte.lecturasActivas()).isEmpty();
        }

        @Test
        @DisplayName("un tipo que no se verifica se cierra sin lecturas")
        void unTipoQueNoSeVerificaSeCierraSinLecturas() {
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(unTipo(null, List.of()));
            estubarGuardado();

            assertThatCode(() -> service.finish(new FinishServiceReportCommand(reporte.getId())))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("con patron y equipo variables basta una lectura, porque no hay cuantas fijadas")
        void conModalidadVariableBastaUnaLectura() {
            EquipmentType tipo = unTipo(VerificationMode.PATRON_EQUIPO_VARIABLE, List.of());
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Barrido completo", null, ServiceResult.OPERATIVO);
            reporte.recordVerification(List.of(VerificationReading.of(
                    laVerificacionDe(tipo).id(), null, 1,
                    new BigDecimal("1"), new BigDecimal("1.1"))));
            reporte.useReferenceStandard(laVerificacionDe(tipo).id(), PATRON_VIGENTE.id());
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            estubarGuardado();

            assertThatCode(() -> service.finish(new FinishServiceReportCommand(reporte.getId())))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("con patron y equipo variables, ninguna lectura no basta")
        void conModalidadVariableNingunaLecturaNoBasta() {
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Barrido completo", null, ServiceResult.OPERATIVO);
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(
                    unTipo(VerificationMode.PATRON_EQUIPO_VARIABLE, List.of()));

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.finish(new FinishServiceReportCommand(reporte.getId())))
                    .withMessageContaining("ninguna lectura");
        }
    }

    @Nested
    @DisplayName("Al llenarlo y al retirarlo")
    class LoDemas {

        @Test
        @DisplayName("el avance por orden sin restriccion no pregunta a las ordenes")
        void avanceSinRestriccion() {
            List<WorkOrderReportProgress> avance = List.of(
                    new WorkOrderReportProgress(ORDEN, 2, 1),
                    new WorkOrderReportProgress(UUID.randomUUID(), 0, 1));
            when(serviceReportPersistencePort.progressByWorkOrder()).thenReturn(avance);

            assertThat(service.progressByWorkOrder(ReadScope.unrestricted())).isEqualTo(avance);
            verify(workOrderServicePort, never()).findAll(any());
        }

        @Test
        @DisplayName("con alcance de cliente, solo el avance de las ordenes que ese cliente ve")
        void avanceAcotado() {
            // Un usuario de cliente no puede saber cuantos reportes lleva la orden de otro: que una
            // orden existe y en que va ya es un dato del otro cliente.
            ReadScope alcance = ReadScope.ofClients(List.of(UUID.randomUUID()));
            WorkOrderReportProgress suya = new WorkOrderReportProgress(ORDEN, 2, 1);
            when(serviceReportPersistencePort.progressByWorkOrder()).thenReturn(List.of(
                    suya, new WorkOrderReportProgress(UUID.randomUUID(), 3, 0)));
            when(workOrderServicePort.findAll(alcance)).thenReturn(List.of(unaOrdenEnEjecucion()));

            assertThat(service.progressByWorkOrder(alcance)).containsExactly(suya);
        }

        @Test
        @DisplayName("poner un patron lo pone en su verificacion, por su identificador: la ficha no se copia (V51)")
        void poneElPatron() {
            EquipmentType tipo = unTipo(VerificationMode.PATRON_EQUIPO_VARIABLE, List.of());
            UUID verificacion = laVerificacionDe(tipo).id();
            ServiceReport reporte = unReporte();
            ReferenceStandardSheet ficha = new ReferenceStandardSheet("MS-F1", "BB-PAT-003", "1 mg a 2 kg",
                    "0,1 mg", LocalDate.of(2026, 4, 30), "Metrologia Andina");
            ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Juego de pesas",
                    "Kern", "KF1-2024-118", "CAL-2026-0412", LocalDate.of(2027, 4, 30), ficha, true, List.of());
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            estubarGuardado();
            when(referenceStandardServicePort.findById(patron.getId())).thenReturn(patron);
            admitir(tipo, verificacion, patron.getId());

            service.useReferenceStandard(
                    new UseReferenceStandardCommand(reporte.getId(), verificacion, patron.getId()));

            assertThat(reporte.patronesActivos()).singleElement().satisfies(usado -> {
                assertThat(usado.idVerificacion()).isEqualTo(verificacion);
                assertThat(usado.idEquipoPatron()).isEqualTo(patron.getId());
            });
            verify(serviceReportPersistencePort).save(reporte);
        }

        @Test
        @DisplayName("en una verificacion que no es del tipo del equipo no se pone, y no se guarda nada")
        void verificacionAjena() {
            EquipmentType tipo = unTipo(VerificationMode.PATRON_EQUIPO_VARIABLE, List.of());
            ServiceReport reporte = unReporte();
            ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Termometro", null,
                    "T-9", "CAL-9", LocalDate.now().plusYears(1), ReferenceStandardSheet.VACIA, true, List.of());
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            // Si la guarda no estuviera, el patron se pondria: se deja disponible para que no sea eso.
            lenient().when(referenceStandardServicePort.findById(patron.getId())).thenReturn(patron);

            assertThatThrownBy(() -> service.useReferenceStandard(
                            new UseReferenceStandardCommand(reporte.getId(), UUID.randomUUID(), patron.getId())))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("no es una verificacion activa");
            assertThat(reporte.getPatrones()).isEmpty();
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("un patron retirado no se puede poner, y no se guarda nada")
        void patronRetirado() {
            EquipmentType tipo = unTipo(VerificationMode.PATRON_EQUIPO_VARIABLE, List.of());
            ServiceReport reporte = unReporte();
            ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Termometro", null,
                    "T-9", "CAL-9", LocalDate.now().plusYears(1), ReferenceStandardSheet.VACIA, false, List.of());
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            when(referenceStandardServicePort.findById(patron.getId())).thenReturn(patron);

            assertThatThrownBy(() -> service.useReferenceStandard(new UseReferenceStandardCommand(
                            reporte.getId(), laVerificacionDe(tipo).id(), patron.getId())))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("retirado");
            assertThat(reporte.getPatrones()).isEmpty();
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("un patron que el catalogo no admite para esa verificacion no se pone, y no se guarda nada")
        void patronFueraDelCatalogo() {
            EquipmentType tipo = unTipo(VerificationMode.PATRON_EQUIPO_VARIABLE, List.of());
            UUID verificacion = laVerificacionDe(tipo).id();
            ServiceReport reporte = unReporte();
            ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Simulador de SpO2", null,
                    "S-9", "CAL-9", LocalDate.now().plusYears(1), ReferenceStandardSheet.VACIA, true, List.of());
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            lenient().when(referenceStandardServicePort.findById(patron.getId())).thenReturn(patron);
            // El catalogo admite otro patron en esta verificacion: la guarda es la del catalogo, no la de vacio.
            admitir(tipo, verificacion, UUID.randomUUID());

            assertThatThrownBy(() -> service.useReferenceStandard(
                            new UseReferenceStandardCommand(reporte.getId(), verificacion, patron.getId())))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("no es de los que el catalogo admite");
            assertThat(reporte.getPatrones()).isEmpty();
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("el catalogo admite por verificacion: el de otra verificacion del mismo tipo no se pone")
        void patronDeOtraVerificacion() {
            EquipmentType tipo = tipoCon(List.of(
                    TypeVerification.of(PRESION, MMHG, VerificationMode.PATRON_EQUIPO_VARIABLE, List.of()),
                    TypeVerification.of(TEMPERATURA, GRADOS, VerificationMode.PATRON_EQUIPO_VARIABLE,
                            List.of())));
            UUID primera = tipo.verificacionesActivas().getFirst().id();
            UUID segunda = tipo.verificacionesActivas().get(1).id();
            ServiceReport reporte = unReporte();
            ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Simulador de SpO2", null,
                    "S-9", "CAL-9", LocalDate.now().plusYears(1), ReferenceStandardSheet.VACIA, true, List.of());
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            when(referenceStandardServicePort.findById(patron.getId())).thenReturn(patron);
            admitir(tipo, primera, patron.getId());

            assertThatThrownBy(() -> service.useReferenceStandard(
                            new UseReferenceStandardCommand(reporte.getId(), segunda, patron.getId())))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("no es de los que el catalogo admite");
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("uno vencido si se puede poner: lo que no deja es cerrar")
        void patronVencidoSePone() {
            // Decision tomada a proposito: la vigencia se juzga el dia del cierre, que es el del servicio.
            EquipmentType tipo = unTipo(VerificationMode.PATRON_EQUIPO_VARIABLE, List.of());
            ServiceReport reporte = unReporte();
            ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Termometro", null,
                    "T-9", "CAL-9", LocalDate.now().minusDays(1), ReferenceStandardSheet.VACIA, true, List.of());
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            estubarGuardado();
            when(referenceStandardServicePort.findById(patron.getId())).thenReturn(patron);
            admitir(tipo, laVerificacionDe(tipo).id(), patron.getId());

            service.useReferenceStandard(new UseReferenceStandardCommand(
                    reporte.getId(), laVerificacionDe(tipo).id(), patron.getId()));

            assertThat(reporte.patronesActivos()).singleElement()
                    .satisfies(usado -> assertThat(usado.idEquipoPatron()).isEqualTo(patron.getId()));
        }

        @Test
        @DisplayName("quitar un patron lo retira y guarda, sin consultar el catalogo")
        void quitaElPatron() {
            UUID verificacion = UUID.randomUUID();
            ServiceReport reporte = unReporte();
            reporte.useReferenceStandard(verificacion, PATRON_VIGENTE.id());
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarGuardado();

            service.removeReferenceStandard(
                    new RemoveReferenceStandardCommand(reporte.getId(), verificacion, PATRON_VIGENTE.id()));

            assertThat(reporte.patronesActivos()).isEmpty();
            verify(serviceReportPersistencePort).save(reporte);
            verify(referenceStandardServicePort, never()).findById(any());
        }

        @Test
        @DisplayName("al cerrar, una verificacion con lecturas y sin patron se nombra por su magnitud")
        void cierreSinPatronDiceLaMagnitud() {
            EquipmentType tipo = unTipo(VerificationMode.PATRON_EQUIPO_VARIABLE, List.of());
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Barrido", null, ServiceResult.OPERATIVO);
            reporte.recordVerification(List.of(VerificationReading.of(laVerificacionDe(tipo).id(), null, 1,
                    new BigDecimal("1"), new BigDecimal("1.1"))));
            reporte.pullEvents();
            estubarReporte(reporte);
            estubarCadenaDelCatalogo(tipo);
            lenient().when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrdenEnEjecucion());

            assertThatThrownBy(() -> service.finish(new FinishServiceReportCommand(reporte.getId())))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("de Presión tiene lecturas");
            assertThat(reporte.getEstado()).isEqualTo(ReportState.BORRADOR);
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("registrar el ingreso pone a los accesorios el orden de la lista, sin consultar otros modulos")
        void registraElIngreso() {
            ServiceReport reporte = unReporte();
            estubarReporte(reporte);
            estubarGuardado();

            service.recordIntake(new RecordIntakeCommand(reporte.getId(), IntakeState.NO_CONFORME, "Rayado",
                    IntakeState.CONFORME, null, List.of(
                            new RecordIntakeCommand.Accessory("Sonda", true, null),
                            new RecordIntakeCommand.Accessory("Cable", false, "Pelado"))));

            assertThat(reporte.getIngresoFisico()).isEqualTo(new IntakeCheck(IntakeState.NO_CONFORME, "Rayado"));
            assertThat(reporte.getIngresoOperativo()).isEqualTo(new IntakeCheck(IntakeState.CONFORME, null));
            assertThat(reporte.accesoriosActivos())
                    .extracting(ReportAccessory::orden, ReportAccessory::nombre, ReportAccessory::observacion)
                    .containsExactly(tuple(1, "Sonda", null), tuple(2, "Cable", "Pelado"));
            verify(serviceReportPersistencePort).save(reporte);
            verify(clientEquipmentServicePort, never()).findById(any(), any());
        }

        @Test
        @DisplayName("sin lista de accesorios se registra sin ninguno")
        void ingresoSinAccesorios() {
            ServiceReport reporte = unReporte();
            estubarReporte(reporte);
            estubarGuardado();

            service.recordIntake(new RecordIntakeCommand(
                    reporte.getId(), IntakeState.CONFORME, null, IntakeState.CONFORME, null, null));

            assertThat(reporte.accesoriosActivos()).isEmpty();
            assertThat(reporte.getIngresoFisico()).isNotNull();
        }

        @Test
        @DisplayName("llenar no consulta el catalogo: son datos del propio reporte")
        void llenarNoConsultaElCatalogo() {
            ServiceReport reporte = unReporte();
            estubarReporte(reporte);
            estubarGuardado();

            service.fill(new FillServiceReportCommand(reporte.getId(), "No enciende", null,
                    "Cambio de fuente", null, ServiceResult.OPERATIVO));

            assertThat(reporte.getFallaReportada()).isEqualTo("No enciende");
            verify(equipmentTypeServicePort, never()).findById(any());
        }

        @Test
        @DisplayName("el historial de un equipo comprueba antes que el equipo existe")
        void elHistorialCompruebaQueElEquipoExiste() {
            when(clientEquipmentServicePort.findById(EQUIPO, ReadScope.unrestricted())).thenReturn(
                    ClientEquipment.rehydrate(EQUIPO, "SN-1", MODELO, AREA, null, null, null, null, null, true));
            when(serviceReportPersistencePort.findByEquipment(EQUIPO)).thenReturn(List.of());

            assertThat(service.findByEquipment(EQUIPO, ReadScope.unrestricted())).isEmpty();
            verify(clientEquipmentServicePort).findById(EQUIPO, ReadScope.unrestricted());
        }
    }

    @Nested
    @DisplayName("El informe congelado (V37, 2026-10-17)")
    class ElInformeCongelado {

        private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 3};

        private ServiceReport cerradoCon(ReportDocument documento) {
            return ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.FINALIZADO, null, null,
                    "Limpieza", null, null, null, List.of(), null, null, List.of(), null, ServiceResult.OPERATIVO,
                    java.time.LocalDateTime.of(2026, 10, 1, 9, 0), List.of(), List.of(), true, documento, false);
        }

        private ReportDocument conLogo(String huella) {
            ReportDocument base = UnDocumento.CUALQUIERA;
            return new ReportDocument(base.version(), base.orden(), base.cliente(), base.equipo(), List.of(),
                    new ReportDocument.Empresa("Ejemplo", null, null, null, null, null, null, null, huella, null),
                    null, null, List.of(), List.of());
        }

        @Test
        @DisplayName("uno cerrado se sirve congelado, con el logo de su huella, sin componer nada")
        void cerradoSeSirveCongelado() {
            DocumentImage logo = new DocumentImage(PNG, "image/png");
            ServiceReport reporte = cerradoCon(conLogo(logo.huella()));
            estubarReporte(reporte);
            when(documentImageStorePort.find(logo.huella())).thenReturn(Optional.of(logo));

            ReportDocumentView vista = service.document(reporte.getId(), ReadScope.unrestricted());

            assertThat(vista.congelado()).isTrue();
            assertThat(vista.documento()).isEqualTo(reporte.getDocumento());
            assertThat(vista.logo()).isEqualTo(logo);
            verify(reportDocumentComposer, never()).compose(any(), any());
        }

        /** Un documento congelado con tres teléfonos y tres correos: como los que se cerraban antes de V72 y V76. */
        private ReportDocument conContactosViejos() {
            ReportDocument base = UnDocumento.CUALQUIERA;
            ReportDocument.Cliente cliente = base.cliente();
            return base.conCliente(new ReportDocument.Cliente(cliente.nombre(), cliente.documento(), cliente.sede(),
                    cliente.direccionSede(), cliente.ciudadSede(), cliente.area(), List.of("Grace Hopper"),
                    List.of("6011111111", "6012222222", "6013333333"),
                    List.of("uno@ejemplo.test", "dos@ejemplo.test", "tres@ejemplo.test")));
        }

        @Test
        @DisplayName("uno cerrado se pinta con los contactos escogidos hoy de su cliente, sin tocar su documento (V76)")
        void cerradoConLosContactosDeHoy() {
            ReportDocument congelado = conContactosViejos();
            ServiceReport reporte = cerradoCon(congelado);
            estubarReporte(reporte);
            UUID cliente = workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()).getIdCliente();
            when(clientDocumentContactsPort.contactsOf(cliente)).thenReturn(Optional.of(
                    new ClientDocumentContactsPort.DocumentContactsOf(List.of("6019999999"), List.of("hoy@ejemplo.test"))));

            ReportDocumentView vista = service.document(reporte.getId(), ReadScope.unrestricted());

            assertThat(vista.congelado()).isTrue();
            assertThat(vista.documento().cliente().telefonos()).containsExactly("6019999999");
            assertThat(vista.documento().cliente().correosVisibles()).containsExactly("hoy@ejemplo.test");
            // Lo demás sigue congelado: el bloque del cliente y el documento entero, salvo los contactos.
            assertThat(vista.documento().cliente().responsables()).containsExactly("Grace Hopper");
            assertThat(vista.documento().cliente().nombre()).isEqualTo(congelado.cliente().nombre());
            assertThat(vista.documento().conCliente(congelado.cliente())).isEqualTo(congelado);
            // Y el reporte conserva su documento: se pintó una copia, nada se guarda.
            assertThat(reporte.getDocumento()).isSameAs(congelado);
            assertThat(reporte.getDocumento().cliente().telefonos())
                    .containsExactly("6011111111", "6012222222", "6013333333");
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("si su cliente no aparece, uno cerrado se pinta con lo que congeló (V76)")
        void cerradoSinCliente() {
            ReportDocument congelado = conContactosViejos();
            ServiceReport reporte = cerradoCon(congelado);
            estubarReporte(reporte);
            when(clientDocumentContactsPort.contactsOf(any())).thenReturn(Optional.empty());

            ReportDocumentView vista = service.document(reporte.getId(), ReadScope.unrestricted());

            assertThat(vista.documento()).isEqualTo(congelado);
        }

        @Test
        @DisplayName("el PDF de uno cerrado imprime los contactos de hoy, también uno cerrado antes de V72 con más (V76)")
        void pdfCerradoConLosContactosDeHoy() {
            ServiceReport reporte = cerradoCon(conContactosViejos());
            estubarReporte(reporte);
            when(clientDocumentContactsPort.contactsOf(any())).thenReturn(Optional.of(
                    new ClientDocumentContactsPort.DocumentContactsOf(List.of("6012222222", "6013333333"),
                            List.of("tres@ejemplo.test"))));
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            service.pdf(reporte.getId(), ReadScope.unrestricted());

            ArgumentCaptor<ReportSheet> hoja = ArgumentCaptor.forClass(ReportSheet.class);
            verify(reportPdfPort).render(hoja.capture());
            assertThat(hoja.getValue().cliente().telefono()).contains("6012222222", "6013333333")
                    .doesNotContain("6011111111");
            assertThat(hoja.getValue().cliente().correo()).contains("tres@ejemplo.test")
                    .doesNotContain("uno@ejemplo.test");
        }

        @Test
        @DisplayName("si su cliente no aparece, el PDF de uno cerrado con cuatro telefonos congelados imprime dos (V76)")
        void pdfCerradoSinClienteConCuatroTelefonos() {
            ReportDocument base = conContactosViejos();
            ReportDocument.Cliente cliente = base.cliente();
            ReportDocument congelado = base.conCliente(new ReportDocument.Cliente(cliente.nombre(), cliente.documento(),
                    cliente.sede(), cliente.direccionSede(), cliente.ciudadSede(), cliente.area(), cliente.responsables(),
                    List.of("6011111111", "6012222222", "6013333333", "6014444444"), cliente.correos()));
            ServiceReport reporte = cerradoCon(congelado);
            estubarReporte(reporte);
            when(clientDocumentContactsPort.contactsOf(any())).thenReturn(Optional.empty());
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            service.pdf(reporte.getId(), ReadScope.unrestricted());

            ArgumentCaptor<ReportSheet> hoja = ArgumentCaptor.forClass(ReportSheet.class);
            verify(reportPdfPort).render(hoja.capture());
            assertThat(hoja.getValue().cliente().telefono()).contains("6011111111", "6012222222")
                    .doesNotContain("6013333333").doesNotContain("6014444444");
            // Lo congelado sigue entero.
            assertThat(reporte.getDocumento().cliente().telefonos()).hasSize(4);
        }

        @Test
        @DisplayName("un borrador no pregunta por los contactos de hoy: ya se compone con ellos (V76)")
        void borradorNoPregunta() {
            ServiceReport reporte = unReporte();
            estubarReporte(reporte);
            EquipmentType tipo = unTipo(null, List.of());
            estubarCadenaDelCatalogo(tipo);
            when(reportDocumentComposer.compose(reporte, tipo))
                    .thenReturn(new ReportDocumentComposer.Composed(UnDocumento.CUALQUIERA, null, null));

            service.document(reporte.getId(), ReadScope.unrestricted());

            verify(clientDocumentContactsPort, never()).contactsOf(any());
        }

        @Test
        @DisplayName("un borrador se compone en vivo, y no guarda ningún logo: leer no escribe")
        void borradorEnVivo() {
            ServiceReport reporte = unReporte();
            estubarReporte(reporte);
            EquipmentType tipo = unTipo(null, List.of());
            estubarCadenaDelCatalogo(tipo);
            DocumentImage logo = new DocumentImage(PNG, "image/png");
            when(reportDocumentComposer.compose(reporte, tipo))
                    .thenReturn(new ReportDocumentComposer.Composed(UnDocumento.CUALQUIERA, logo, null));

            ReportDocumentView vista = service.document(reporte.getId(), ReadScope.unrestricted());

            assertThat(vista.congelado()).isFalse();
            assertThat(vista.documento()).isEqualTo(UnDocumento.CUALQUIERA);
            assertThat(vista.logo()).isEqualTo(logo);
            verify(documentImageStorePort, never()).store(any());
        }

        @Test
        @DisplayName("cerrar congela lo compuesto en ese momento, y guarda su versión del logo")
        void cerrarGuardaElLogo() {
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            estubarReporte(reporte);
            EquipmentType tipo = unTipo(null, List.of());
            estubarCadenaDelCatalogo(tipo);
            estubarGuardado();
            DocumentImage logo = new DocumentImage(PNG, "image/png");
            when(reportDocumentComposer.compose(reporte, tipo))
                    .thenReturn(new ReportDocumentComposer.Composed(UnDocumento.CUALQUIERA, logo, null));

            ServiceReport cerrado = service.finish(new FinishServiceReportCommand(reporte.getId()));

            assertThat(cerrado.getDocumento()).isEqualTo(UnDocumento.CUALQUIERA);
            verify(documentImageStorePort).store(logo);
        }

        @Test
        @DisplayName("cerrar guarda también la versión de la firma del ingeniero, y el congelado la recupera por su huella")
        void laFirmaDelIngeniero() {
            ServiceReport reporte = unReporte();
            reporte.fill(null, null, "Limpieza", null, ServiceResult.OPERATIVO);
            estubarReporte(reporte);
            EquipmentType tipo = unTipo(null, List.of());
            estubarCadenaDelCatalogo(tipo);
            estubarGuardado();
            DocumentImage firma = new DocumentImage(PNG, "image/png");
            ReportDocument base = UnDocumento.CUALQUIERA;
            ReportDocument conFirma = new ReportDocument(base.version(), base.orden(), base.cliente(), base.equipo(),
                    List.of(), null, "Ana Pérez", firma.huella(), List.of(), List.of());
            when(reportDocumentComposer.compose(reporte, tipo))
                    .thenReturn(new ReportDocumentComposer.Composed(conFirma, null, firma));

            ServiceReport cerrado = service.finish(new FinishServiceReportCommand(reporte.getId()));
            verify(documentImageStorePort).store(firma);

            when(documentImageStorePort.find(firma.huella())).thenReturn(Optional.of(firma));
            ReportDocumentView vista = service.document(cerrado.getId(), ReadScope.unrestricted());
            assertThat(vista.firmaIngeniero()).isEqualTo(firma);
            assertThat(vista.logo()).isNull();
        }

        @Test
        @DisplayName("al arrancar, los cerrados sin documento se congelan tarde y se guardan")
        void congelarTarde() {
            ServiceReport viejo = cerradoCon(null);
            when(serviceReportPersistencePort.findFinishedWithoutDocument()).thenReturn(List.of(viejo));
            EquipmentType tipo = unTipo(null, List.of());
            estubarCadenaDelCatalogo(tipo);
            when(reportDocumentComposer.compose(viejo, tipo))
                    .thenReturn(new ReportDocumentComposer.Composed(UnDocumento.CUALQUIERA, null, null));

            assertThat(service.freezeClosedWithoutDocument()).isEqualTo(1);

            assertThat(viejo.isDocumentoTardio()).isTrue();
            verify(serviceReportPersistencePort).save(viejo);
            verify(documentImageStorePort, never()).store(any());
        }
    }

    @Nested
    @DisplayName("La firma de quien recibe (V39, 2026-10-17; solo de lo cerrado desde el 2026-12-15)")
    class LaFirmaDeQuienRecibe {

        private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 5};
        private static final DocumentImage FIRMA = new DocumentImage(PNG, "image/png");
        private static final Handover ANA = new Handover("Ana Pérez", "52123456", "Jefe de enfermeria");
        private static final Handover LUIS = new Handover("Luis Gómez", null, null);
        private static final java.time.LocalDateTime ANTES = java.time.LocalDateTime.of(2026, 10, 2, 8, 0);

        private SignReceiptCommand firmar(ServiceReport reporte, ReceiptScope alcance) {
            return new SignReceiptCommand(
                    reporte.getId(), "Ana Pérez", "52123456", "Jefe de enfermeria", PNG, alcance);
        }

        /** La firma de un área o de la orden, con los reportes que la ventana enseña: el pedido primero. */
        private SignReceiptCommand firmarLista(ServiceReport pedido, ReceiptScope alcance, ServiceReport... otros) {
            List<UUID> ids = new ArrayList<>();
            ids.add(pedido.getId());
            for (ServiceReport otro : otros) {
                ids.add(otro.getId());
            }
            return conLista(pedido.getId(), alcance, ids);
        }

        private SignReceiptCommand conLista(UUID id, ReceiptScope alcance, List<UUID> ids) {
            return new SignReceiptCommand(
                    id, "Ana Pérez", "52123456", "Jefe de enfermeria", PNG, alcance, null, ids);
        }

        private ServiceReport borradorDe(UUID equipo) {
            ServiceReport reporte = ServiceReport.open(ORDEN, equipo);
            reporte.pullEvents();
            return reporte;
        }

        private ClientEquipment unidad(UUID id, UUID area) {
            return ClientEquipment.rehydrate(id, "SN-" + id, MODELO, area, null, null, null, null, null, true);
        }

        private ServiceReport cerrado() {
            return cerradoDe(EQUIPO);
        }

        private ServiceReport cerradoDe(UUID equipo) {
            return ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, equipo, ReportState.FINALIZADO, null, null,
                    "Limpieza", null, null, null, List.of(), null, null, List.of(), null, ServiceResult.OPERATIVO,
                    java.time.LocalDateTime.of(2026, 10, 1, 9, 0), List.of(), List.of(), true,
                    UnDocumento.CUALQUIERA, false);
        }

        private ServiceReport cerradoYFirmadoDe(UUID equipo) {
            ServiceReport reporte = cerradoDe(equipo);
            reporte.signReceipt(LUIS, "b".repeat(64), ANTES);
            reporte.pullEvents();
            return reporte;
        }

        /** Un borrador de antes del 2026-12-15, cuando se firmaba antes de cerrar: conserva su firma. */
        private ServiceReport borradorFirmadoDeAntes(UUID equipo) {
            return ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, equipo, ReportState.BORRADOR, null, null,
                    "Limpieza", null, null, null, List.of(), null, null, List.of(), LUIS, ServiceResult.OPERATIVO,
                    null, List.of(), List.of(), true, null, false,
                    new com.malphasos.malphasos.report.domain.serviceReport.ReceiptSignature("b".repeat(64), ANTES),
                    null);
        }

        /** Que no se firmó nada ni se guardó la imagen: el todo o nada del área y de la orden. */
        private void nadaFirmado(ServiceReport... reportes) {
            assertThat(reportes).allSatisfy(reporte -> assertThat(reporte.getFirmaRecibe()).isNull());
            verify(documentImageStorePort, never()).store(any());
            verify(serviceReportPersistencePort, never()).save(any());
            verify(eventDispatcherPort, never()).dispatch(any(ServiceReportReceiptSignedEvent.class));
        }

        @Test
        @DisplayName("firmar un cerrado guarda la imagen una vez, apunta a ella por su huella y publica el hecho")
        void firmar() {
            ServiceReport reporte = cerrado();
            estubarReporte(reporte);
            estubarGuardado();

            List<ServiceReport> firmados = service.signReceipt(firmar(reporte, ReceiptScope.REPORTE));

            assertThat(firmados).containsExactly(reporte);
            assertThat(reporte.getRecibe()).isEqualTo(ANA);
            assertThat(reporte.getFirmaRecibe().huella()).isEqualTo(FIRMA.huella());
            verify(documentImageStorePort).store(FIRMA);
            verify(eventDispatcherPort).dispatch(any(ServiceReportReceiptSignedEvent.class));
            // Solo este: no se mira la orden ni el área.
            verify(serviceReportPersistencePort, never()).findByWorkOrder(any());
            verify(clientEquipmentServicePort, never()).findByServiceArea(any(), any());
        }

        @Test
        @DisplayName("un borrador no se firma: 409 y ni la imagen se guarda")
        void unBorradorNoSeFirma() {
            ServiceReport reporte = unReporte();
            estubarReporte(reporte);

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.signReceipt(firmar(reporte, ReceiptScope.REPORTE)))
                    .withMessage("Solo se firma el recibido de un reporte cerrado");

            nadaFirmado(reporte);
            assertThat(reporte.getRecibe()).isNull();
        }

        @Test
        @DisplayName("la hora de la firma es la del reloj de la empresa: a las diez de la noche en Bogotá sigue siendo hoy")
        void laHoraEsLaDeLaEmpresa() {
            // 2026-01-02 03:00 UTC es el 1 de enero a las 22:00 en Bogotá.
            org.springframework.test.util.ReflectionTestUtils.setField(service, "reloj",
                    Clock.fixed(java.time.Instant.parse("2026-01-02T03:00:00Z"), ZoneId.of("America/Bogota")));
            ServiceReport reporte = cerrado();
            estubarReporte(reporte);
            estubarGuardado();

            service.signReceipt(firmar(reporte, ReceiptScope.REPORTE));

            assertThat(reporte.getFirmaRecibe().firmada()).isEqualTo(LocalDateTime.of(2026, 1, 1, 22, 0));
        }

        @Test
        @DisplayName("RF-21: a la orden, con todo cerrado, firma los que no tienen firma y salta los firmados y retirados")
        void aplicarALaOrden() {
            ServiceReport pedido = cerrado();
            ServiceReport otroCerrado = cerradoDe(UUID.randomUUID());
            ServiceReport cerradoSinFirma = cerradoDe(UUID.randomUUID());
            ServiceReport yaFirmado = cerradoYFirmadoDe(UUID.randomUUID());
            // Retirado, aunque fuera un borrador, no cuenta: ya no está en la orden.
            ServiceReport retirado = borradorDe(UUID.randomUUID());
            retirado.deactivate();
            estubarReporte(pedido);
            estubarGuardado();
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN))
                    .thenReturn(List.of(otroCerrado, pedido, yaFirmado, cerradoSinFirma, retirado));

            List<ServiceReport> firmados =
                    service.signReceipt(firmarLista(pedido, ReceiptScope.ORDEN, otroCerrado, cerradoSinFirma));

            assertThat(firmados).containsExactly(pedido, otroCerrado, cerradoSinFirma);
            assertThat(List.of(pedido, otroCerrado, cerradoSinFirma)).allSatisfy(firmado -> {
                assertThat(firmado.getRecibe()).isEqualTo(ANA);
                assertThat(firmado.getFirmaRecibe().huella()).isEqualTo(FIRMA.huella());
                assertThat(firmado.getFirmaRecibe().firmada()).isEqualTo(pedido.getFirmaRecibe().firmada());
            });
            assertThat(yaFirmado.getFirmaRecibe().huella()).isEqualTo("b".repeat(64));
            assertThat(yaFirmado.getRecibe()).isEqualTo(LUIS);
            assertThat(retirado.getFirmaRecibe()).isNull();
            // Una imagen para los tres.
            verify(documentImageStorePort).store(FIRMA);
            verify(serviceReportPersistencePort, never()).save(yaFirmado);
            verify(serviceReportPersistencePort, never()).save(retirado);
            // Toda la orden: el área no se consulta.
            verify(clientEquipmentServicePort, never()).findByServiceArea(any(), any());
        }

        @Test
        @DisplayName("a la orden, con el reporte de la ruta en medio de la lista: los firma todos, el pedido primero")
        void elPedidoEnMedioDeLaLista() {
            ServiceReport pedido = cerrado();
            ServiceReport primero = cerradoDe(UUID.randomUUID());
            ServiceReport ultimo = cerradoDe(UUID.randomUUID());
            estubarReporte(pedido);
            estubarGuardado();
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(primero, pedido, ultimo));

            List<ServiceReport> firmados = service.signReceipt(conLista(pedido.getId(), ReceiptScope.ORDEN,
                    List.of(primero.getId(), pedido.getId(), ultimo.getId())));

            assertThat(firmados).containsExactly(pedido, primero, ultimo);
            assertThat(List.of(pedido, primero, ultimo))
                    .allSatisfy(firmado -> assertThat(firmado.getFirmaRecibe()).isNotNull());
        }

        @Test
        @DisplayName("a la orden, con un reporte activo sin cerrar: 409, «Falta 1», y ninguno firmado")
        void laOrdenConUnBorrador() {
            ServiceReport pedido = cerrado();
            ServiceReport otroCerrado = cerradoDe(UUID.randomUUID());
            ServiceReport abierto = borradorDe(UUID.randomUUID());
            estubarReporte(pedido);
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(pedido, otroCerrado, abierto));

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.signReceipt(firmarLista(pedido, ReceiptScope.ORDEN, otroCerrado)))
                    .withMessageStartingWith("Falta 1 reporte por cerrar en la orden");

            nadaFirmado(pedido, otroCerrado, abierto);
        }

        @Test
        @DisplayName("a la orden con varios sin cerrar, dice cuántos faltan, el pedido incluido si es un borrador")
        void laOrdenDiceCuantosFaltan() {
            ServiceReport pedido = unReporte();
            ServiceReport otroCerrado = cerradoDe(UUID.randomUUID());
            ServiceReport abierto = borradorDe(UUID.randomUUID());
            estubarReporte(pedido);
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(pedido, otroCerrado, abierto));

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.signReceipt(firmarLista(pedido, ReceiptScope.ORDEN, otroCerrado)))
                    .withMessageStartingWith("Faltan 2 reportes por cerrar en la orden");

            nadaFirmado(pedido, otroCerrado, abierto);
        }

        @Test
        @DisplayName("un borrador de antes que ya estaba firmado también falta por cerrar: la orden espera")
        void borradorFirmadoDeAntesTambienFalta() {
            ServiceReport pedido = cerrado();
            ServiceReport viejo = borradorFirmadoDeAntes(UUID.randomUUID());
            estubarReporte(pedido);
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(pedido, viejo));

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.signReceipt(firmarLista(pedido, ReceiptScope.ORDEN)))
                    .withMessageStartingWith("Falta 1 reporte por cerrar en la orden");

            assertThat(pedido.getFirmaRecibe()).isNull();
            assertThat(viejo.getFirmaRecibe().huella()).isEqualTo("b".repeat(64));
            assertThat(viejo.getRecibe()).isEqualTo(LUIS);
            verify(documentImageStorePort, never()).store(any());
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("un reporte sustituido vuelve a estar por firmar: su sustituto cerrado se firma con la orden")
        void elSustitutoSeFirma() {
            UUID equipo = UUID.randomUUID();
            ServiceReport pedido = cerrado();
            ServiceReport sustituido = cerradoYFirmadoDe(equipo);
            sustituido.deactivate();
            sustituido.pullEvents();
            ServiceReport sustituto = cerradoDe(equipo);
            estubarReporte(pedido);
            estubarGuardado();
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(pedido, sustituido, sustituto));

            List<ServiceReport> firmados = service.signReceipt(firmarLista(pedido, ReceiptScope.ORDEN, sustituto));

            assertThat(firmados).containsExactly(pedido, sustituto);
            assertThat(sustituto.getRecibe()).isEqualTo(ANA);
            assertThat(sustituido.getRecibe()).isEqualTo(LUIS);
        }

        @Test
        @DisplayName("RF-21: al área, con todo el área cerrado, firma los de su área aunque otra tenga borradores")
        void aplicarAlArea() {
            UUID vecino = UUID.randomUUID();
            UUID deOtraArea = UUID.randomUUID();
            ServiceReport pedido = cerrado();
            ServiceReport delArea = cerradoDe(vecino);
            ServiceReport ajenoAbierto = borradorDe(deOtraArea);
            ServiceReport yaFirmado = cerradoYFirmadoDe(vecino);
            estubarReporte(pedido);
            estubarGuardado();
            when(clientEquipmentServicePort.findById(EQUIPO, ReadScope.unrestricted()))
                    .thenReturn(unidad(EQUIPO, AREA));
            when(clientEquipmentServicePort.findById(vecino, ReadScope.unrestricted()))
                    .thenReturn(unidad(vecino, AREA));
            when(clientEquipmentServicePort.findByServiceArea(AREA, ReadScope.unrestricted()))
                    .thenReturn(List.of(unidad(EQUIPO, AREA), unidad(vecino, AREA)));
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN))
                    .thenReturn(List.of(ajenoAbierto, pedido, delArea, yaFirmado));

            List<ServiceReport> firmados = service.signReceipt(firmarLista(pedido, ReceiptScope.AREA, delArea));

            assertThat(firmados).containsExactly(pedido, delArea);
            assertThat(delArea.getRecibe()).isEqualTo(ANA);
            assertThat(ajenoAbierto.getFirmaRecibe()).isNull();
            assertThat(yaFirmado.getRecibe()).isEqualTo(LUIS);
            verify(documentImageStorePort).store(FIRMA);
            verify(serviceReportPersistencePort, never()).save(ajenoAbierto);
        }

        @Test
        @DisplayName("al área con uno sin cerrar en ella: 409 que habla del área, y ninguno firmado")
        void elAreaConUnBorrador() {
            UUID vecino = UUID.randomUUID();
            ServiceReport pedido = cerrado();
            ServiceReport abierto = borradorDe(vecino);
            estubarReporte(pedido);
            when(clientEquipmentServicePort.findById(EQUIPO, ReadScope.unrestricted()))
                    .thenReturn(unidad(EQUIPO, AREA));
            when(clientEquipmentServicePort.findByServiceArea(AREA, ReadScope.unrestricted()))
                    .thenReturn(List.of(unidad(EQUIPO, AREA), unidad(vecino, AREA)));
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(pedido, abierto));

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.signReceipt(firmarLista(pedido, ReceiptScope.AREA)))
                    .withMessageStartingWith("Falta 1 reporte por cerrar en el area");

            nadaFirmado(pedido, abierto);
        }

        @Test
        @DisplayName("se bloquean los reportes de la orden antes de leer ninguno: dos firmas a la vez se ponen en fila")
        void bloqueaAntesDeLeer() {
            ServiceReport reporte = cerrado();
            estubarReporte(reporte);
            estubarGuardado();

            service.signReceipt(firmar(reporte, ReceiptScope.REPORTE));

            org.mockito.InOrder orden = org.mockito.Mockito.inOrder(serviceReportPersistencePort);
            orden.verify(serviceReportPersistencePort).lockWorkOrderOf(reporte.getId());
            orden.verify(serviceReportPersistencePort).findById(reporte.getId());
        }

        @Test
        @DisplayName("sustituir también bloquea antes de leer: una firma de la orden no lo deja activo otra vez")
        void sustituirBloqueaAntesDeLeer() {
            ServiceReport reporte = cerrado();
            estubarReporte(reporte);
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ExecutionState.EJECUTADA, false));

            assertThatIllegalStateException().isThrownBy(() -> service.replace(
                    new com.malphasos.malphasos.report.application.services.serviceReport.commands
                            .ReplaceServiceReportCommand(reporte.getId())));

            org.mockito.InOrder orden = org.mockito.Mockito.inOrder(serviceReportPersistencePort);
            orden.verify(serviceReportPersistencePort).lockWorkOrderOf(reporte.getId());
            orden.verify(serviceReportPersistencePort).findById(reporte.getId());
        }

        @Test
        @DisplayName("con AREA u ORDEN sin la lista de reportes: 400, sin bloquear ni leer nada")
        void sinListaEs400() {
            UUID id = UUID.randomUUID();

            for (ReceiptScope alcance : new ReceiptScope[] {ReceiptScope.AREA, ReceiptScope.ORDEN}) {
                assertThatIllegalArgumentException()
                        .isThrownBy(() -> service.signReceipt(conLista(id, alcance, null)))
                        .withMessageContaining("hay que decir que reportes se firman");
                assertThatIllegalArgumentException()
                        .isThrownBy(() -> service.signReceipt(conLista(id, alcance, List.of())));
            }
            verify(serviceReportPersistencePort, never()).lockWorkOrderOf(any());
            verify(serviceReportPersistencePort, never()).findById(any());
        }

        @Test
        @DisplayName("una lista mal hecha es 400: repetidos, un vacío, sin el de la ruta, más de 500, u otro con REPORTE")
        void listaMalHecha() {
            UUID id = UUID.randomUUID();
            UUID otro = UUID.randomUUID();
            List<UUID> conNulo = new ArrayList<>(List.of(id));
            conNulo.add(null);
            List<UUID> demasiados = new ArrayList<>(List.of(id));
            while (demasiados.size() <= 500) {
                demasiados.add(UUID.randomUUID());
            }

            assertThatIllegalArgumentException()
                    .isThrownBy(() -> service.signReceipt(conLista(id, ReceiptScope.ORDEN, List.of(id, otro, id))))
                    .withMessageContaining("repetir");
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> service.signReceipt(conLista(id, ReceiptScope.ORDEN, conNulo)));
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> service.signReceipt(conLista(id, ReceiptScope.AREA, List.of(otro))))
                    .withMessageContaining("el de la ruta");
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> service.signReceipt(conLista(id, ReceiptScope.ORDEN, demasiados)))
                    .withMessageContaining("500");
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> service.signReceipt(conLista(id, ReceiptScope.REPORTE, List.of(otro))))
                    .withMessageContaining("REPORTE");
            verify(serviceReportPersistencePort, never()).lockWorkOrderOf(any());
        }

        @Test
        @DisplayName("con REPORTE la lista puede ser solo el de la ruta")
        void reporteConSuLista() {
            ServiceReport reporte = cerrado();
            estubarReporte(reporte);
            estubarGuardado();

            assertThat(service.signReceipt(conLista(reporte.getId(), ReceiptScope.REPORTE, List.of(reporte.getId()))))
                    .containsExactly(reporte);
        }

        @Test
        @DisplayName("ORDEN con una lista a la que le falta uno por firmar: 409, la lista cambió, y ninguno firmado")
        void laOrdenConUnaListaCorta() {
            ServiceReport pedido = cerrado();
            ServiceReport otro = cerradoDe(UUID.randomUUID());
            ServiceReport nuevo = cerradoDe(UUID.randomUUID());
            estubarReporte(pedido);
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(pedido, otro, nuevo));

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.signReceipt(firmarLista(pedido, ReceiptScope.ORDEN, otro)))
                    .withMessageStartingWith("La lista de reportes cambio");

            nadaFirmado(pedido, otro, nuevo);
        }

        @Test
        @DisplayName("una lista con uno ya firmado, retirado o de otra orden: 409, la lista cambió, y ninguno firmado")
        void unoDeLaListaYaNoVale() {
            ServiceReport pedido = cerrado();
            ServiceReport firmado = cerradoYFirmadoDe(UUID.randomUUID());
            ServiceReport retirado = cerradoDe(UUID.randomUUID());
            retirado.deactivate();
            retirado.pullEvents();
            ServiceReport deOtraOrden = ServiceReport.rehydrate(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    ReportState.FINALIZADO, null, null, "Limpieza", null, null, null, List.of(), null, null, List.of(),
                    null, ServiceResult.OPERATIVO, java.time.LocalDateTime.of(2026, 10, 1, 9, 0), List.of(), List.of(),
                    true, UnDocumento.CUALQUIERA, false);
            estubarReporte(pedido);
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(pedido, firmado, retirado));

            for (ServiceReport malo : List.of(firmado, retirado, deOtraOrden)) {
                assertThatIllegalStateException()
                        .isThrownBy(() -> service.signReceipt(firmarLista(pedido, ReceiptScope.ORDEN, malo)))
                        .withMessageStartingWith("La lista de reportes cambio");
            }
            nadaFirmado(pedido);
        }

        @Test
        @DisplayName("AREA con uno de otra orden, retirado o firmado en la lista: 409 y ninguno firmado, sin la cuenta de"
                + " la orden que lo tapa")
        void unoDeLaListaDelAreaYaNoVale() {
            // Con ORDEN, la cuenta de los que faltan por firmar ya rechaza una lista con uno ajeno; con AREA no hay
            // cuenta, y lo único que lo rechaza es que cada uno de la lista sea un reporte activo de esta orden.
            ServiceReport pedido = cerrado();
            ServiceReport firmado = cerradoYFirmadoDe(EQUIPO);
            ServiceReport retirado = cerradoDe(EQUIPO);
            retirado.deactivate();
            retirado.pullEvents();
            ServiceReport deOtraOrden = ServiceReport.rehydrate(UUID.randomUUID(), UUID.randomUUID(), EQUIPO,
                    ReportState.FINALIZADO, null, null, "Limpieza", null, null, null, List.of(), null, null, List.of(),
                    null, ServiceResult.OPERATIVO, java.time.LocalDateTime.of(2026, 10, 1, 9, 0), List.of(), List.of(),
                    true, UnDocumento.CUALQUIERA, false);
            estubarReporte(pedido);
            when(clientEquipmentServicePort.findById(EQUIPO, ReadScope.unrestricted())).thenReturn(unidad(EQUIPO, AREA));
            when(clientEquipmentServicePort.findByServiceArea(AREA, ReadScope.unrestricted()))
                    .thenReturn(List.of(unidad(EQUIPO, AREA)));
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(pedido, firmado, retirado));

            for (ServiceReport malo : List.of(deOtraOrden, retirado, firmado)) {
                assertThatIllegalStateException()
                        .isThrownBy(() -> service.signReceipt(firmarLista(pedido, ReceiptScope.AREA, malo)))
                        .withMessageStartingWith("La lista de reportes cambio");
            }
            nadaFirmado(pedido);
        }

        @Test
        @DisplayName("AREA tras ejecutar la orden, con un equipo trasladado: firma exactamente la lista, no el área de hoy")
        void elAreaConUnEquipoTrasladado() {
            UUID trasladado = UUID.randomUUID();
            UUID otraArea = UUID.randomUUID();
            UUID vecinoDeOtraArea = UUID.randomUUID();
            ServiceReport pedido = cerrado();
            // Estaba en el área del pedido al ejecutar la orden; hoy está en otra.
            ServiceReport delTrasladado = cerradoDe(trasladado);
            // Está hoy en esa otra área, pero la ventana no lo enseñó en este grupo: no se firma.
            ServiceReport deLaOtraArea = cerradoDe(vecinoDeOtraArea);
            estubarReporte(pedido);
            estubarGuardado();
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()))
                    .thenReturn(unaOrden(ExecutionState.EJECUTADA, true));
            when(clientEquipmentServicePort.findById(EQUIPO, ReadScope.unrestricted())).thenReturn(unidad(EQUIPO, AREA));
            when(clientEquipmentServicePort.findById(trasladado, ReadScope.unrestricted()))
                    .thenReturn(unidad(trasladado, otraArea));
            when(clientEquipmentServicePort.findByServiceArea(AREA, ReadScope.unrestricted()))
                    .thenReturn(List.of(unidad(EQUIPO, AREA)));
            when(clientEquipmentServicePort.findByServiceArea(otraArea, ReadScope.unrestricted()))
                    .thenReturn(List.of(unidad(trasladado, otraArea), unidad(vecinoDeOtraArea, otraArea)));
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN))
                    .thenReturn(List.of(pedido, delTrasladado, deLaOtraArea));

            List<ServiceReport> firmados = service.signReceipt(firmarLista(pedido, ReceiptScope.AREA, delTrasladado));

            assertThat(firmados).containsExactly(pedido, delTrasladado);
            assertThat(delTrasladado.getRecibe()).isEqualTo(ANA);
            assertThat(deLaOtraArea.getFirmaRecibe()).isNull();
            verify(serviceReportPersistencePort, never()).save(deLaOtraArea);
        }

        @Test
        @DisplayName("AREA: un borrador en el área de hoy de un equipo de la lista también falta por cerrar")
        void elAreaDeHoyDeUnoDeLaLista() {
            UUID trasladado = UUID.randomUUID();
            UUID otraArea = UUID.randomUUID();
            UUID vecinoDeOtraArea = UUID.randomUUID();
            ServiceReport pedido = cerrado();
            ServiceReport delTrasladado = cerradoDe(trasladado);
            ServiceReport abierto = borradorDe(vecinoDeOtraArea);
            estubarReporte(pedido);
            when(clientEquipmentServicePort.findById(EQUIPO, ReadScope.unrestricted())).thenReturn(unidad(EQUIPO, AREA));
            when(clientEquipmentServicePort.findById(trasladado, ReadScope.unrestricted()))
                    .thenReturn(unidad(trasladado, otraArea));
            when(clientEquipmentServicePort.findByServiceArea(AREA, ReadScope.unrestricted()))
                    .thenReturn(List.of(unidad(EQUIPO, AREA)));
            when(clientEquipmentServicePort.findByServiceArea(otraArea, ReadScope.unrestricted()))
                    .thenReturn(List.of(unidad(trasladado, otraArea), unidad(vecinoDeOtraArea, otraArea)));
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(pedido, delTrasladado, abierto));

            assertThatIllegalStateException()
                    .isThrownBy(() -> service.signReceipt(firmarLista(pedido, ReceiptScope.AREA, delTrasladado)))
                    .withMessageStartingWith("Falta 1 reporte por cerrar en el area");

            nadaFirmado(pedido, delTrasladado, abierto);
        }

        @Test
        @DisplayName("sin alcance, el comando firma solo el reporte pedido")
        void sinAlcance() {
            assertThat(new SignReceiptCommand(UUID.randomUUID(), "Ana", null, null, PNG, null).alcance())
                    .isEqualTo(ReceiptScope.REPORTE);
        }

        @Test
        @DisplayName("si el pedido ya está firmado falla, aunque se aplique a la orden, y no guarda nada")
        void pedidoYaFirmado() {
            ServiceReport pedido = cerradoYFirmadoDe(EQUIPO);
            ServiceReport otro = cerradoDe(UUID.randomUUID());
            estubarReporte(pedido);
            lenient().when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(pedido, otro));

            assertThatThrownBy(() -> service.signReceipt(firmarLista(pedido, ReceiptScope.ORDEN, otro)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("La lista de reportes cambio");

            assertThat(otro.getFirmaRecibe()).isNull();
            verify(documentImageStorePort, never()).store(any());
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("una imagen que no es PNG se rechaza antes de guardar nada")
        void noEsPng() {
            ServiceReport reporte = cerrado();
            estubarReporte(reporte);

            assertThatThrownBy(() -> service.signReceipt(new SignReceiptCommand(reporte.getId(), "Ana Pérez", null,
                            null, "<svg/>".getBytes(java.nio.charset.StandardCharsets.UTF_8), ReceiptScope.REPORTE)))
                    .isInstanceOf(IllegalArgumentException.class);

            nadaFirmado(reporte);
        }

        @Test
        @DisplayName("sin nombre no se firma")
        void sinNombre() {
            ServiceReport reporte = cerrado();
            estubarReporte(reporte);

            assertThatThrownBy(() -> service.signReceipt(
                            new SignReceiptCommand(reporte.getId(), " ", null, null, PNG, ReceiptScope.REPORTE)))
                    .isInstanceOf(IllegalArgumentException.class);
            verify(serviceReportPersistencePort, never()).save(any());
        }

        @Test
        @DisplayName("el informe congelado trae la firma de quien recibe, leída por su huella")
        void elInformeLaTrae() {
            ServiceReport reporte = cerrado();
            reporte.signReceipt(ANA, FIRMA.huella(), java.time.LocalDateTime.of(2026, 10, 3, 10, 0));
            estubarReporte(reporte);
            when(documentImageStorePort.find(FIRMA.huella())).thenReturn(Optional.of(FIRMA));

            ReportDocumentView vista = service.document(reporte.getId(), ReadScope.unrestricted());

            assertThat(vista.firmaRecibe()).isEqualTo(FIRMA);
            assertThat(vista.congelado()).isTrue();
        }

        @Test
        @DisplayName("un borrador firmado antes del 2026-12-15, compuesto en vivo, también la trae")
        void elBorradorLaTrae() {
            ServiceReport reporte = ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.BORRADOR,
                    null, null, "Limpieza", null, null, null, List.of(), null, null, List.of(), ANA,
                    ServiceResult.OPERATIVO, null, List.of(), List.of(), true, null, false,
                    new com.malphasos.malphasos.report.domain.serviceReport.ReceiptSignature(
                            FIRMA.huella(), java.time.LocalDateTime.of(2026, 10, 3, 10, 0)),
                    null);
            estubarReporte(reporte);
            EquipmentType tipo = unTipo(null, List.of());
            estubarCadenaDelCatalogo(tipo);
            when(reportDocumentComposer.compose(reporte, tipo))
                    .thenReturn(new ReportDocumentComposer.Composed(UnDocumento.CUALQUIERA, null, null));
            when(documentImageStorePort.find(FIRMA.huella())).thenReturn(Optional.of(FIRMA));

            ReportDocumentView vista = service.document(reporte.getId(), ReadScope.unrestricted());

            assertThat(vista.firmaRecibe()).isEqualTo(FIRMA);
            assertThat(vista.congelado()).isFalse();
        }

        @Test
        @DisplayName("sin firmar, el informe no trae firma de quien recibe")
        void sinFirmar() {
            ServiceReport reporte = cerrado();
            estubarReporte(reporte);

            assertThat(service.document(reporte.getId(), ReadScope.unrestricted()).firmaRecibe()).isNull();
        }
    }

    @Nested
    @DisplayName("El informe en PDF (RF-17, 2026-10-17)")
    class ElPdf {

        @Test
        @DisplayName("un cerrado se convierte desde su copia congelada, con su firma, y se llama por su número")
        void cerrado() {
            DocumentImage firma = new DocumentImage(
                    new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 8}, "image/png");
            ServiceReport reporte = ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.FINALIZADO,
                    null, null, "Limpieza", null, null, null, List.of(), null, null, List.of(), null,
                    ServiceResult.OPERATIVO, java.time.LocalDateTime.of(2026, 10, 1, 9, 0), List.of(), List.of(), true,
                    UnDocumento.CUALQUIERA, false);
            reporte.signReceipt(new Handover("Ana Pérez", null, null), firma.huella(),
                    java.time.LocalDateTime.of(2026, 10, 2, 9, 0));
            estubarReporte(reporte);
            when(documentImageStorePort.find(firma.huella())).thenReturn(Optional.of(firma));
            byte[] bytes = "%PDF-1.7".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            when(reportPdfPort.render(any())).thenReturn(bytes);

            ReportPdf pdf = service.pdf(reporte.getId(), ReadScope.unrestricted());

            assertThat(pdf.nombre()).isEqualTo("informe-" + reporte.numero() + ".pdf");
            assertThat(pdf.contenido()).isEqualTo(bytes);
            ArgumentCaptor<ReportSheet> hoja = ArgumentCaptor.forClass(ReportSheet.class);
            verify(reportPdfPort).render(hoja.capture());
            assertThat(hoja.getValue().borrador()).isFalse();
            assertThat(hoja.getValue().numero()).isEqualTo(reporte.numero());
            assertThat(hoja.getValue().firmas().firmaRecibe()).isEqualTo(firma.dataUri());
            // Congelado: no se compone nada en vivo.
            verify(reportDocumentComposer, never()).compose(any(), any());
        }

        @Test
        @DisplayName("un borrador se compone en vivo y sale marcado como borrador")
        void borrador() {
            ServiceReport reporte = unReporte();
            estubarReporte(reporte);
            EquipmentType tipo = unTipo(null, List.of());
            estubarCadenaDelCatalogo(tipo);
            when(reportDocumentComposer.compose(reporte, tipo))
                    .thenReturn(new ReportDocumentComposer.Composed(UnDocumento.CUALQUIERA, null, null));
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            service.pdf(reporte.getId(), ReadScope.unrestricted());

            ArgumentCaptor<ReportSheet> hoja = ArgumentCaptor.forClass(ReportSheet.class);
            verify(reportPdfPort).render(hoja.capture());
            assertThat(hoja.getValue().borrador()).isTrue();
        }

        @Test
        @DisplayName("un cerrado de calibración se imprime con el informe de calibración, con lo que congeló su cierre (2026-12-11)")
        void calibracionCerrada() {
            ServiceReport reporte = UnaCalibracion.termohigrometro().ejemplo().vista().reporte();
            estubarReporte(reporte);
            estubarLaOrdenDe(reporte);
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            ReportPdf pdf = service.pdf(reporte.getId(), ReadScope.unrestricted());

            // Un PDF por reporte: el de calibración reemplaza al técnico, con su nombre.
            assertThat(pdf.nombre()).isEqualTo("informe-calibracion-8C42F1.pdf");
            ArgumentCaptor<PrintableReport> hoja = ArgumentCaptor.forClass(PrintableReport.class);
            verify(reportPdfPort).render(hoja.capture());
            assertThat(hoja.getValue()).isInstanceOfSatisfying(CalibrationSheet.class, calibracion -> {
                assertThat(calibracion.borrador()).isFalse();
                assertThat(calibracion.estado().conformes()).isEqualTo("16 de 16");
                assertThat(calibracion.parametros().get(0).pruebas().get(0).filas().get(0).incertidumbre())
                        .isEqualTo("±0,31");
            });
            verify(reportDocumentComposer, never()).compose(any(), any());
        }

        @Test
        @DisplayName("un cerrado de calibración se imprime con los contactos escogidos hoy de su cliente, como el técnico (V76)")
        void calibracionCerradaConLosContactosDeHoy() {
            ServiceReport reporte = UnaCalibracion.termohigrometro().ejemplo().vista().reporte();
            estubarReporte(reporte);
            estubarLaOrdenDe(reporte);
            UUID cliente = workOrderServicePort.findById(reporte.getIdOrdenTrabajo(), ReadScope.unrestricted())
                    .getIdCliente();
            when(clientDocumentContactsPort.contactsOf(cliente)).thenReturn(Optional.of(
                    new ClientDocumentContactsPort.DocumentContactsOf(List.of("6019999999", "6018888888"),
                            List.of("hoy@ejemplo.test"))));
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            service.pdf(reporte.getId(), ReadScope.unrestricted());

            ArgumentCaptor<PrintableReport> hoja = ArgumentCaptor.forClass(PrintableReport.class);
            verify(reportPdfPort).render(hoja.capture());
            assertThat(hoja.getValue()).isInstanceOfSatisfying(CalibrationSheet.class, calibracion -> {
                assertThat(calibracion.cliente().telefono()).contains("6019999999", "6018888888");
                assertThat(calibracion.cliente().correo()).isEqualTo("hoy@ejemplo.test");
                // Y lo calculado sigue siendo lo congelado: solo cambian los contactos.
                assertThat(calibracion.estado().conformes()).isEqualTo("16 de 16");
            });
            // El reporte conserva lo que congeló.
            assertThat(reporte.getDocumento().cliente().telefonos()).doesNotContain("6019999999");
        }

        @Test
        @DisplayName("un cerrado de calibración imprime el texto que congeló su cierre, sin recalcular ni redondear (2026-12-11)")
        void calibracionCerradaImprimeLoCongelado() {
            // Años después, con el texto congelado del primer punto alterado: calcular daría +1,00 y ±0,31.
            org.springframework.test.util.ReflectionTestUtils.setField(service, "reloj",
                    Clock.fixed(java.time.Instant.parse("2030-01-01T15:00:00Z"), ZoneId.of("America/Bogota")));
            UnaCalibracion calibracion = UnaCalibracion.termohigrometro();
            ServiceReport reporte = calibracion.cerradoCon(
                    UnaCalibracion.conPrimerPuntoAlterado(calibracion.ejemplo().vista().documento()));
            estubarReporte(reporte);
            estubarLaOrdenDe(reporte);
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            service.pdf(reporte.getId(), ReadScope.unrestricted());

            ArgumentCaptor<PrintableReport> hoja = ArgumentCaptor.forClass(PrintableReport.class);
            verify(reportPdfPort).render(hoja.capture());
            assertThat(hoja.getValue()).isInstanceOfSatisfying(CalibrationSheet.class, cerrada -> {
                var filas = cerrada.parametros().get(0).pruebas().get(0).filas();
                assertThat(filas.get(0).error()).isEqualTo("+1,234");
                assertThat(filas.get(0).incertidumbre()).isEqualTo("±0,5");
                assertThat(filas.get(0).marcado()).isTrue();
                assertThat(filas.get(1).incertidumbre()).isEqualTo("±0,31");
                assertThat(cerrada.estado().marcados()).isEqualTo("8 con *");
            });
            verify(reportDocumentComposer, never()).compose(any(), any());
        }

        @Test
        @DisplayName("un cerrado de calibración de la versión 3 se calcula con la plantilla que congeló, sin componer en vivo (2026-12-11)")
        void calibracionCerradaVersion3() {
            org.springframework.test.util.ReflectionTestUtils.setField(service, "reloj",
                    Clock.fixed(java.time.Instant.parse("2030-01-01T15:00:00Z"), ZoneId.of("America/Bogota")));
            UnaCalibracion calibracion = UnaCalibracion.termohigrometro();
            // La plantilla congelada y ningún resultado: lo que escribía el cierre antes de la versión 4.
            ServiceReport reporte = calibracion.cerradoCon(calibracion.documento());
            estubarReporte(reporte);
            estubarLaOrdenDe(reporte);
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            ReportPdf pdf = service.pdf(reporte.getId(), ReadScope.unrestricted());

            assertThat(pdf.nombre()).isEqualTo("informe-calibracion-8C42F1.pdf");
            ArgumentCaptor<PrintableReport> hoja = ArgumentCaptor.forClass(PrintableReport.class);
            verify(reportPdfPort).render(hoja.capture());
            assertThat(hoja.getValue()).isInstanceOfSatisfying(CalibrationSheet.class, cerrada -> {
                assertThat(cerrada.parametros().get(0).pruebas().get(0).filas())
                        .extracting(CalibrationSheet.Fila::incertidumbre).containsOnly("±0,31");
                assertThat(cerrada.estado().conformes()).isEqualTo("16 de 16");
            });
            verify(reportDocumentComposer, never()).compose(any(), any());
        }

        @Test
        @DisplayName("un borrador de calibración se imprime con la plantilla de hoy, calculado contra el día del reloj")
        void calibracionBorrador() {
            // El reloj en el día del servicio, para calcular contra un día fijo. Un certificado vencido daría la
            // misma U —su U es la copiada—: solo añadiría lo que falta para cerrar.
            org.springframework.test.util.ReflectionTestUtils.setField(service, "reloj",
                    Clock.fixed(java.time.Instant.parse("2026-08-25T15:00:00Z"), ZoneId.of("America/Bogota")));
            UnaCalibracion calibracion = UnaCalibracion.termohigrometro().borrador();
            ServiceReport reporte = ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.BORRADOR,
                    null, null, null, null, null, null, List.of(), null, null, List.of(), null, null, null, List.of(),
                    List.of(), true, null, false, null, null, calibracion.registro());
            estubarReporte(reporte);
            EquipmentType tipo = unTipo(null, List.of());
            estubarCadenaDelCatalogo(tipo);
            when(reportDocumentComposer.compose(reporte, tipo))
                    .thenReturn(new ReportDocumentComposer.Composed(calibracion.documento(), null, null));
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            ReportPdf pdf = service.pdf(reporte.getId(), ReadScope.unrestricted());

            assertThat(pdf.nombre()).isEqualTo("informe-calibracion-" + reporte.numero() + ".pdf");
            ArgumentCaptor<PrintableReport> hoja = ArgumentCaptor.forClass(PrintableReport.class);
            verify(reportPdfPort).render(hoja.capture());
            assertThat(hoja.getValue()).isInstanceOfSatisfying(CalibrationSheet.class, borrador -> {
                assertThat(borrador.borrador()).isTrue();
                assertThat(borrador.parametros().get(0).pruebas().get(0).filas().get(0).incertidumbre())
                        .isEqualTo("±0,31");
            });
        }

        @Test
        @DisplayName("con alcance acotado, el reporte de otro cliente no existe y no se convierte")
        void otroCliente() {
            ServiceReport reporte = unReporte();
            estubarReporte(reporte);
            WorkOrder orden = unaOrdenEnEjecucion();
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted())).thenReturn(orden);

            assertThatThrownBy(() -> service.pdf(reporte.getId(), ReadScope.ofClients(List.of(UUID.randomUUID()))))
                    .isInstanceOf(ServiceReportNotFoundException.class);
            verify(reportPdfPort, never()).render(any());
        }

        /** Un gestor de transacciones sin base: abre, marca la transacción activa y la cierra como el de verdad. */
        private static final class GestorSinBase
                extends org.springframework.transaction.support.AbstractPlatformTransactionManager {

            @Override
            protected Object doGetTransaction() {
                return new Object();
            }

            @Override
            protected void doBegin(Object transaccion, org.springframework.transaction.TransactionDefinition definicion) {
            }

            @Override
            protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus estado) {
            }

            @Override
            protected void doRollback(org.springframework.transaction.support.DefaultTransactionStatus estado) {
            }
        }

        /**
         * El servicio como lo sirve Spring: detrás del mismo interceptor que aplica cada {@code @Transactional}, y con
         * su transacción de lectura sobre el mismo gestor. Así un {@code @Transactional} en {@code pdf} abriría una
         * transacción alrededor de la conversión, como en la aplicación.
         */
        private ServiceReportServicePort comoLoSirveSpring() {
            GestorSinBase gestor = new GestorSinBase();
            org.springframework.test.util.ReflectionTestUtils.invokeMethod(service, "usarTransacciones", gestor);
            org.springframework.aop.framework.ProxyFactory fabrica = new org.springframework.aop.framework.ProxyFactory(service);
            fabrica.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(
                    (org.springframework.transaction.TransactionManager) gestor,
                    new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));

            return (ServiceReportServicePort) fabrica.getProxy();
        }

        @Test
        @DisplayName("se lee en una transacción de solo lectura y se convierte fuera de ella: esperar al conversor no ocupa una conexión (2026-12-11)")
        void fueraDeLaTransaccion() {
            ServiceReport reporte = ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.FINALIZADO,
                    null, null, "Limpieza", null, null, null, List.of(), null, null, List.of(), null,
                    ServiceResult.OPERATIVO, java.time.LocalDateTime.of(2026, 10, 1, 9, 0), List.of(), List.of(), true,
                    UnDocumento.CUALQUIERA, false);
            List<Boolean> lecturas = new java.util.ArrayList<>();
            when(serviceReportPersistencePort.findById(reporte.getId())).thenAnswer(invocacion -> {
                lecturas.add(org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive());
                lecturas.add(org.springframework.transaction.support.TransactionSynchronizationManager
                        .isCurrentTransactionReadOnly());
                return Optional.of(reporte);
            });
            List<Boolean> conversiones = new java.util.ArrayList<>();
            when(reportPdfPort.render(any())).thenAnswer(invocacion -> {
                conversiones.add(org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive());
                return new byte[] {1};
            });

            ReportPdf pdf = comoLoSirveSpring().pdf(reporte.getId(), ReadScope.unrestricted());

            assertThat(pdf.nombre()).isEqualTo("informe-" + reporte.numero() + ".pdf");
            assertThat(lecturas).containsExactly(true, true);
            assertThat(conversiones).containsExactly(false);
        }

        @Test
        @DisplayName("fuera de la transacción, el reporte de otro cliente sigue sin existir y no se convierte (2026-12-11)")
        void otroClienteFueraDeLaTransaccion() {
            ServiceReport reporte = unReporte();
            estubarReporte(reporte);

            assertThatThrownBy(() -> comoLoSirveSpring()
                    .pdf(reporte.getId(), ReadScope.ofClients(List.of(UUID.randomUUID()))))
                    .isInstanceOf(ServiceReportNotFoundException.class);
            verify(reportPdfPort, never()).render(any());
        }
    }

    @Nested
    @DisplayName("Los informes de una orden en un ZIP (2026-10-31)")
    class LosInformesDeUnaOrden {

        private ServiceReport cerradoDe(UUID equipo) {
            return cerrado(UUID.randomUUID(), equipo);
        }

        private ServiceReport cerrado(UUID id, UUID equipo) {
            return ServiceReport.rehydrate(id, ORDEN, equipo, ReportState.FINALIZADO, null, null,
                    "Limpieza", null, null, null, List.of(), null, null, List.of(), null, ServiceResult.OPERATIVO,
                    java.time.LocalDateTime.of(2026, 10, 1, 9, 0), List.of(), List.of(), true,
                    UnDocumento.CUALQUIERA, false);
        }

        @Test
        @DisplayName("con todos cerrados, un PDF por reporte activo, por número, y el ZIP con el de la orden")
        void todosCerrados() {
            // Identificadores fijos, y llegan al revés: con unos al azar, la mitad de las veces ya vendrían en orden.
            ServiceReport uno = cerrado(UUID.fromString("aaaaaa00-0000-0000-0000-000000000000"), UUID.randomUUID());
            ServiceReport otro = cerrado(UUID.fromString("bbbbbb00-0000-0000-0000-000000000000"), UUID.randomUUID());
            ServiceReport retirado = unReporte();
            retirado.deactivate();
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(otro, retirado, uno));
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});
            estubarResumen();

            ReportArchive archivo = service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted());

            String numero = unaOrdenEnEjecucion().numero();
            assertThat(archivo.nombre()).isEqualTo("informes-orden-" + numero + ".zip");
            // El resumen de la orden va delante, y tras él su cronograma (2026-10-31).
            assertThat(archivo.informes()).extracting(ReportPdf::nombre).containsExactly("orden-" + numero + ".pdf",
                    "cronograma-orden-" + numero + ".pdf", "informe-AAAAAA.pdf", "informe-BBBBBB.pdf");
            assertThat(archivo.informes().get(0).contenido()).isEqualTo(RESUMEN);
            assertThat(archivo.informes().get(1).contenido()).isEqualTo(CRONOGRAMA);
            // Un retirado borrador no impide descargar ni entra: no es de la orden.
            verify(reportPdfPort, org.mockito.Mockito.times(2)).render(any());
        }

        @Test
        @DisplayName("en el ZIP los contactos de hoy del cliente se leen una vez para todos los informes de la orden (V76)")
        void contactosUnaVezPorOrden() {
            ServiceReport uno = cerrado(UUID.fromString("aaaaaa00-0000-0000-0000-000000000000"), UUID.randomUUID());
            ServiceReport dos = cerrado(UUID.fromString("bbbbbb00-0000-0000-0000-000000000000"), UUID.randomUUID());
            ServiceReport tres = cerrado(UUID.fromString("cccccc00-0000-0000-0000-000000000000"), UUID.randomUUID());
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(uno, dos, tres));
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});
            estubarResumen(sinPeriodicidad());
            UUID cliente = workOrderServicePort.findById(ORDEN, ReadScope.unrestricted()).getIdCliente();
            when(clientDocumentContactsPort.contactsOf(cliente)).thenReturn(Optional.of(
                    new ClientDocumentContactsPort.DocumentContactsOf(List.of("6019999999"), List.of())));

            service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted());

            verify(clientDocumentContactsPort, org.mockito.Mockito.times(1)).contactsOf(any());
            ArgumentCaptor<ReportSheet> hojas = ArgumentCaptor.forClass(ReportSheet.class);
            verify(reportPdfPort, org.mockito.Mockito.times(3)).render(hojas.capture());
            assertThat(hojas.getAllValues()).extracting(hoja -> hoja.cliente().telefono())
                    .containsOnly("6019999999");
        }

        @Test
        @DisplayName("QA: en el ZIP la orden no se vuelve a leer por cada informe para saber su cliente (V76)")
        void laOrdenUnaVezPorZip() {
            ServiceReport uno = cerrado(UUID.fromString("aaaaaa00-0000-0000-0000-000000000000"), UUID.randomUUID());
            ServiceReport dos = cerrado(UUID.fromString("bbbbbb00-0000-0000-0000-000000000000"), UUID.randomUUID());
            ServiceReport tres = cerrado(UUID.fromString("cccccc00-0000-0000-0000-000000000000"), UUID.randomUUID());
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(uno, dos, tres));
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});
            estubarResumen(sinPeriodicidad());
            org.mockito.Mockito.clearInvocations(workOrderServicePort);

            service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted());

            // Una sola: la que comprueba el alcance y trae la orden. Los tres informes la reutilizan.
            verify(workOrderServicePort, org.mockito.Mockito.atMost(1)).findById(ORDEN, ReadScope.unrestricted());
            verify(reportPdfPort, org.mockito.Mockito.times(3)).render(any());
        }

        @Test
        @DisplayName("en el ZIP, un reporte de calibración lleva su informe de calibración y el resto el técnico (2026-12-11)")
        void conUnaCalibracion() {
            ServiceReport calibracion = UnaCalibracion.termohigrometro().ejemplo().vista().reporte();
            estubarLaOrdenDe(calibracion);
            ServiceReport tecnico = cerrado(UUID.fromString("aaaaaa00-0000-0000-0000-000000000000"), UUID.randomUUID());
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(tecnico, calibracion));
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});
            estubarResumen(sinPeriodicidad());

            ReportArchive archivo = service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted());

            assertThat(archivo.informes()).extracting(ReportPdf::nombre).endsWith(
                    "informe-calibracion-8C42F1.pdf", "informe-AAAAAA.pdf");
            ArgumentCaptor<PrintableReport> hojas = ArgumentCaptor.forClass(PrintableReport.class);
            verify(reportPdfPort, org.mockito.Mockito.times(2)).render(hojas.capture());
            assertThat(hojas.getAllValues()).hasExactlyElementsOfTypes(CalibrationSheet.class, ReportSheet.class);
        }

        @Test
        @DisplayName("lo que otro módulo añade al ZIP va tras el resumen y sale del mismo resumen (2026-11-22)")
        void conUnaExtension() {
            ServiceReport uno = cerrado(UUID.fromString("aaaaaa00-0000-0000-0000-000000000000"), UUID.randomUUID());
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(uno));
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});
            estubarResumen();
            List<WorkOrderSummarySheet> recibidos = new java.util.ArrayList<>();
            WorkOrderArchiveExtension extension = resumen -> {
                recibidos.add(resumen);
                return new ReportPdf("orden-" + resumen.numero() + ".xlsx", new byte[] {7});
            };
            org.springframework.test.util.ReflectionTestUtils.setField(service, "extensionesDelZip", List.of(extension));

            ReportArchive archivo = service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted());

            // El número del resumen es el del documento de la orden; en estos datos de prueba no coincide.
            assertThat(archivo.informes()).extracting(ReportPdf::nombre).startsWith(
                    "orden-" + unaOrdenEnEjecucion().numero() + ".pdf", "orden-" + recibidos.get(0).numero() + ".xlsx");
            ArgumentCaptor<WorkOrderSummarySheet> alPdf = ArgumentCaptor.forClass(WorkOrderSummarySheet.class);
            verify(workOrderSummaryPdfPort).render(alPdf.capture());
            assertThat(recibidos).containsExactly(alPdf.getValue());
        }

        /** Tres informes cerrados, por número: AAAAAA, BBBBBB y CCCCCC. */
        private List<ServiceReport> tresCerrados() {
            return List.of(cerrado(UUID.fromString("cccccc00-0000-0000-0000-000000000000"), UUID.randomUUID()),
                    cerrado(UUID.fromString("aaaaaa00-0000-0000-0000-000000000000"), UUID.randomUUID()),
                    cerrado(UUID.fromString("bbbbbb00-0000-0000-0000-000000000000"), UUID.randomUUID()));
        }

        @Test
        @DisplayName("los PDF del ZIP se convierten a la vez, y salen en su orden (2026-12-05)")
        void enParalelo() throws Exception {
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(tresCerrados());
            estubarResumen(sinPeriodicidad());
            // Cada informe espera a que los otros dos estén convirtiéndose: uno tras otro, no acabaría nunca.
            java.util.concurrent.CyclicBarrier juntos = new java.util.concurrent.CyclicBarrier(3);
            java.util.concurrent.atomic.AtomicInteger orden = new java.util.concurrent.atomic.AtomicInteger();
            when(reportPdfPort.render(any())).thenAnswer(invocacion -> {
                juntos.await(5, java.util.concurrent.TimeUnit.SECONDS);
                // Y acaban al revés de como empezaron, para que el orden del ZIP no salga del de llegada.
                Thread.sleep(50L * (3 - orden.incrementAndGet()));
                return new byte[] {1};
            });
            java.util.concurrent.ExecutorService hilos = java.util.concurrent.Executors.newFixedThreadPool(4);
            org.springframework.test.util.ReflectionTestUtils.setField(service, "conversiones", hilos);

            try {
                ReportArchive archivo = service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted());

                assertThat(archivo.informes()).extracting(ReportPdf::nombre).containsExactly(
                        "orden-" + unaOrdenEnEjecucion().numero() + ".pdf", "informe-AAAAAA.pdf",
                        "informe-BBBBBB.pdf", "informe-CCCCCC.pdf");
            } finally {
                hilos.shutdownNow();
            }
        }

        @Test
        @DisplayName("ninguna conversión ocurre con la transacción abierta, y lo que se lee, sí (2026-12-05)")
        void fueraDeLaTransaccion() {
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(tresCerrados());
            estubarResumen();
            boolean[] abierta = {false};
            org.springframework.test.util.ReflectionTestUtils.setField(service, "lectura",
                    new org.springframework.transaction.support.TransactionOperations() {
                        @Override
                        public <T> T execute(org.springframework.transaction.support.TransactionCallback<T> accion) {
                            abierta[0] = true;
                            try {
                                return accion.doInTransaction(null);
                            } finally {
                                abierta[0] = false;
                            }
                        }
                    });
            List<Boolean> conversiones = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
            List<Boolean> lecturas = new java.util.ArrayList<>();
            when(reportPdfPort.render(any())).thenAnswer(invocacion -> {
                conversiones.add(abierta[0]);
                return new byte[] {1};
            });
            when(workOrderSummaryPdfPort.render(any())).thenAnswer(invocacion -> {
                conversiones.add(abierta[0]);
                return new byte[] {2};
            });
            when(workOrderSchedulePdfPort.render(any())).thenAnswer(invocacion -> {
                conversiones.add(abierta[0]);
                return new byte[] {3};
            });
            when(serviceCompanyServicePort.find()).thenAnswer(invocacion -> {
                lecturas.add(abierta[0]);
                return Optional.empty();
            });

            service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted());

            assertThat(conversiones).hasSize(5).containsOnly(false);
            assertThat(lecturas).isNotEmpty().containsOnly(true);
        }

        @Test
        @DisplayName("si una conversión falla, el ZIP falla con el mismo error, y no envuelto (2026-12-05)")
        void unaConversionFalla() {
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(tresCerrados());
            estubarResumen(sinPeriodicidad());
            com.malphasos.malphasos.report.application.ports.output.ReportPdfUnavailableException caido =
                    new com.malphasos.malphasos.report.application.ports.output.ReportPdfUnavailableException(
                            new RuntimeException("Gotenberg no responde"));
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1}).thenThrow(caido);
            java.util.concurrent.ExecutorService hilos = java.util.concurrent.Executors.newFixedThreadPool(4);
            org.springframework.test.util.ReflectionTestUtils.setField(service, "conversiones", hilos);

            try {
                assertThatThrownBy(() -> service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted())).isSameAs(caido);
            } finally {
                hilos.shutdownNow();
            }
        }

        @Test
        @DisplayName("con un reporte en borrador no se descarga, y no se convierte ninguno")
        void unoSinCerrar() {
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN))
                    .thenReturn(List.of(cerradoDe(UUID.randomUUID()), unReporte()));

            assertThatThrownBy(() -> service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("1 reporte(s) sin cerrar");
            verify(reportPdfPort, never()).render(any());
            verify(workOrderSummaryPdfPort, never()).render(any());
            verify(workOrderSchedulePdfPort, never()).render(any());
        }

        @Test
        @DisplayName("una orden sin reportes activos no tiene nada que descargar")
        void sinReportes() {
            ServiceReport retirado = cerradoDe(UUID.randomUUID());
            retirado.deactivate();
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(retirado));

            assertThatThrownBy(() -> service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted()))
                    .isInstanceOf(IllegalStateException.class);
            verify(reportPdfPort, never()).render(any());
        }

        private static final byte[] RESUMEN = "%PDF-resumen".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        private static final byte[] CRONOGRAMA = "%PDF-cronograma".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

        /** El documento de la orden —anual— y sus dos conversiones: lo que piden el resumen y el cronograma. */
        private void estubarResumen() {
            estubarResumen(com.malphasos.malphasos.report.application.sheet.UnaOrdenAtendida.documento(null));
        }

        private void estubarResumen(com.malphasos.malphasos.workorder.domain.workOrder.WorkOrderDocument documento) {
            when(workOrderServicePort.documentOf(any())).thenReturn(documento);
            lenient().when(workOrderSummaryPdfPort.render(any())).thenReturn(RESUMEN);
            lenient().when(workOrderSchedulePdfPort.render(any())).thenReturn(CRONOGRAMA);
        }

        /** El documento de la orden de las pruebas, sin periodicidad: un correctivo, por ejemplo. */
        private com.malphasos.malphasos.workorder.domain.workOrder.WorkOrderDocument sinPeriodicidad() {
            var base = com.malphasos.malphasos.report.application.sheet.UnaOrdenAtendida.documento(null);

            return new com.malphasos.malphasos.workorder.domain.workOrder.WorkOrderDocument(base.version(),
                    base.numero(), "CORRECTIVO", false, null, base.fechaMantenimiento(), null, base.cliente(),
                    base.sede(), base.ingeniero(), base.equipos());
        }

        @Test
        @DisplayName("el cronograma del ZIP sale del documento de la orden y de sus reportes, con la empresa de hoy")
        void elCronograma() {
            ServiceReport uno = cerrado(UUID.fromString("aaaaaa00-0000-0000-0000-000000000000"),
                    com.malphasos.malphasos.report.application.sheet.UnaOrdenAtendida.MONITOR);
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(uno));
            estubarResumen();
            ServiceCompany empresa = org.mockito.Mockito.mock(ServiceCompany.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
            when(empresa.getDatos().nombre()).thenReturn("Empresa de Prueba");
            when(empresa.logo()).thenReturn(Optional.empty());
            when(serviceCompanyServicePort.find()).thenReturn(Optional.of(empresa));

            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            ReportPdf pdf = service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted()).informes().get(1);

            assertThat(pdf.nombre()).isEqualTo("cronograma-orden-" + unaOrdenEnEjecucion().numero() + ".pdf");
            assertThat(pdf.contenido()).isEqualTo(CRONOGRAMA);
            ArgumentCaptor<com.malphasos.malphasos.report.application.model.WorkOrderScheduleSheet> hoja =
                    ArgumentCaptor.forClass(com.malphasos.malphasos.report.application.model.WorkOrderScheduleSheet.class);
            verify(workOrderSchedulePdfPort).render(hoja.capture());
            assertThat(hoja.getValue().empresa()).isEqualTo("Empresa de Prueba");
            assertThat(hoja.getValue().idOrden()).isEqualTo(ORDEN);
            // Sin ejecución en el documento, la fecha programada más un año: es anual.
            assertThat(hoja.getValue().proximo()).isEqualTo("14 oct 2027");
            assertThat(hoja.getValue().filas()).hasSize(1);
            verify(workOrderServicePort).documentOf(unaOrdenEnEjecucion());
        }

        @Test
        @DisplayName("aprobada, el resumen y el cronograma del ZIP llevan a quien aprobó, su cargo y su firma (V54)")
        void conAprobacion() {
            ServiceReport uno = cerrado(UUID.fromString("aaaaaa00-0000-0000-0000-000000000000"),
                    com.malphasos.malphasos.report.application.sheet.UnaOrdenAtendida.MONITOR);
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(uno));
            estubarResumen();
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});
            UUID supervisor = UUID.randomUUID();
            when(workOrderApprovalServicePort.findActive(ORDEN, ReadScope.unrestricted())).thenReturn(Optional.of(
                    com.malphasos.malphasos.workorder.domain.approval.WorkOrderApproval.rehydrate(UUID.randomUUID(),
                            ORDEN, supervisor, supervisor, "huella", java.time.LocalDateTime.of(2026, 11, 2, 9, 0),
                            true)));
            when(personCommunicationPort.findById(supervisor)).thenReturn(
                    new com.malphasos.malphasos.person.application.model.communication.PersonCommunicationResponse(
                            supervisor, "1", "Luis", null, "Peña", null, null, true, List.of(), List.of()));
            when(clientServicePort.findById(any(), any())).thenReturn(
                    com.malphasos.malphasos.client.domain.client.Client.rehydrate(UUID.randomUUID(), "900",
                            com.malphasos.malphasos.client.domain.client.IdentificationType.NIT_JURIDICO, "Clínica",
                            "CLI", UUID.randomUUID(), true, List.of(), List.of(), List.of(
                                    new com.malphasos.malphasos.client.domain.client.ClientSupervisor(
                                            supervisor, "Ingeniero biomédico"))));
            com.malphasos.malphasos.shared.domain.image.DocumentImage firma =
                    new com.malphasos.malphasos.shared.domain.image.DocumentImage(new byte[] {7}, "image/png");
            when(documentImageStorePort.find("huella")).thenReturn(Optional.of(firma));

            service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted());

            var aprobacion = new com.malphasos.malphasos.report.application.model.ApprovalLine("Luis Peña",
                    "Supervisor responsable · Ingeniero biomédico · Aprobó el 02 nov 2026", firma.dataUri());
            ArgumentCaptor<WorkOrderSummarySheet> resumen = ArgumentCaptor.forClass(WorkOrderSummarySheet.class);
            verify(workOrderSummaryPdfPort).render(resumen.capture());
            assertThat(resumen.getValue().aprobacion()).isEqualTo(aprobacion);
            ArgumentCaptor<com.malphasos.malphasos.report.application.model.WorkOrderScheduleSheet> cronograma =
                    ArgumentCaptor.forClass(com.malphasos.malphasos.report.application.model.WorkOrderScheduleSheet.class);
            verify(workOrderSchedulePdfPort).render(cronograma.capture());
            assertThat(cronograma.getValue().aprobacion()).isEqualTo(aprobacion);
        }

        @Test
        @DisplayName("aprobada por un supervisor sin cargo, sale sin cargo y no rompe: el cargo es opcional (2026-11-02)")
        void conAprobacionSinCargo() {
            // Respondía 500: se leía el cargo antes de elegir al supervisor, y findFirst() lanza sobre un nulo.
            ServiceReport uno = cerrado(UUID.fromString("aaaaaa00-0000-0000-0000-000000000000"),
                    com.malphasos.malphasos.report.application.sheet.UnaOrdenAtendida.MONITOR);
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(uno));
            estubarResumen();
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});
            UUID supervisor = UUID.randomUUID();
            when(workOrderApprovalServicePort.findActive(ORDEN, ReadScope.unrestricted())).thenReturn(Optional.of(
                    com.malphasos.malphasos.workorder.domain.approval.WorkOrderApproval.rehydrate(UUID.randomUUID(),
                            ORDEN, supervisor, supervisor, "huella", java.time.LocalDateTime.of(2026, 11, 2, 9, 0),
                            true)));
            when(personCommunicationPort.findById(supervisor)).thenReturn(
                    new com.malphasos.malphasos.person.application.model.communication.PersonCommunicationResponse(
                            supervisor, "1", "Luis", null, "Peña", null, null, true, List.of(), List.of()));
            when(clientServicePort.findById(any(), any())).thenReturn(
                    com.malphasos.malphasos.client.domain.client.Client.rehydrate(UUID.randomUUID(), "900",
                            com.malphasos.malphasos.client.domain.client.IdentificationType.NIT_JURIDICO, "Clínica",
                            "CLI", UUID.randomUUID(), true, List.of(), List.of(), List.of(
                                    new com.malphasos.malphasos.client.domain.client.ClientSupervisor(
                                            supervisor, null))));
            when(documentImageStorePort.find("huella")).thenReturn(Optional.empty());

            service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted());

            ArgumentCaptor<WorkOrderSummarySheet> resumen = ArgumentCaptor.forClass(WorkOrderSummarySheet.class);
            verify(workOrderSummaryPdfPort).render(resumen.capture());
            assertThat(resumen.getValue().aprobacion().detalle())
                    .isEqualTo("Supervisor responsable · Aprobó el 02 nov 2026");
        }

        @Test
        @DisplayName("una orden sin periodicidad no lleva cronograma en el ZIP")
        void sinCronograma() {
            ServiceReport uno = cerrado(UUID.fromString("aaaaaa00-0000-0000-0000-000000000000"), UUID.randomUUID());
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(uno));
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});
            estubarResumen(sinPeriodicidad());

            ReportArchive archivo = service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted());

            String numero = unaOrdenEnEjecucion().numero();
            assertThat(archivo.informes()).extracting(ReportPdf::nombre)
                    .containsExactly("orden-" + numero + ".pdf", "informe-AAAAAA.pdf");
            verify(workOrderSchedulePdfPort, never()).render(any());
        }

        @Test
        @DisplayName("el resumen del ZIP sale del documento de la orden y de sus reportes, con la empresa de hoy")
        void elResumen() {
            UUID equipo = UUID.randomUUID();
            ServiceReport uno = cerrado(UUID.fromString("aaaaaa00-0000-0000-0000-000000000000"), equipo);
            when(serviceReportPersistencePort.findByWorkOrder(ORDEN)).thenReturn(List.of(uno));
            estubarResumen();
            ServiceCompany empresa = org.mockito.Mockito.mock(ServiceCompany.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
            when(empresa.getDatos().nombre()).thenReturn("Empresa de Prueba");
            when(empresa.logo()).thenReturn(Optional.empty());
            when(serviceCompanyServicePort.find()).thenReturn(Optional.of(empresa));

            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            ReportPdf pdf = service.pdfsOfWorkOrder(ORDEN, ReadScope.unrestricted()).informes().get(0);

            assertThat(pdf.nombre()).isEqualTo("orden-" + unaOrdenEnEjecucion().numero() + ".pdf");
            assertThat(pdf.contenido()).isEqualTo(RESUMEN);
            ArgumentCaptor<WorkOrderSummarySheet> hoja = ArgumentCaptor.forClass(WorkOrderSummarySheet.class);
            verify(workOrderSummaryPdfPort).render(hoja.capture());
            assertThat(hoja.getValue().empresa()).isEqualTo("Empresa de Prueba");
            assertThat(hoja.getValue().idOrden()).isEqualTo(ORDEN);
            assertThat(hoja.getValue().totales().equipos()).isEqualTo(1);
            // El documento es el que da la orden, congelado o de hoy: este módulo no lo compone.
            verify(workOrderServicePort).documentOf(unaOrdenEnEjecucion());
        }

        @Test
        @DisplayName("la orden de otro cliente no existe, y no se lee ni se convierte nada")
        void ordenAjena() {
            ReadScope soloOtro = ReadScope.ofClients(List.of(UUID.randomUUID()));
            when(workOrderServicePort.findById(ORDEN, soloOtro)).thenThrow(new WorkOrderNotFoundException(ORDEN));
            // Si la guarda no estuviera, esto daría reportes que convertir.
            lenient().when(serviceReportPersistencePort.findByWorkOrder(ORDEN))
                    .thenReturn(List.of(cerradoDe(UUID.randomUUID())));
            lenient().when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            assertThatThrownBy(() -> service.pdfsOfWorkOrder(ORDEN, soloOtro))
                    .isInstanceOf(WorkOrderNotFoundException.class);
            verify(reportPdfPort, never()).render(any());
            verify(workOrderSummaryPdfPort, never()).render(any());
            verify(workOrderSchedulePdfPort, never()).render(any());
        }
    }

    /**
     * Los contactos de hoy de un informe cerrado (V76) con el alcance de quien pide (QA, 2026-12-18): el cliente se
     * resuelve después de la guarda del alcance, nunca antes, y es el de la orden del informe. Cada prueba estuba
     * {@code contactsOf} con {@code lenient()} para que, si la guarda faltara, no fallara por el camino equivocado.
     */
    @Nested
    @DisplayName("Los contactos de hoy y el alcance (V76, QA)")
    class ContactosDeHoyYAlcance {

        private ServiceReport cerradoDeLaOrden() {
            return ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.FINALIZADO, null, null,
                    "Limpieza", null, null, null, List.of(), null, null, List.of(), null, ServiceResult.OPERATIVO,
                    java.time.LocalDateTime.of(2026, 10, 1, 9, 0), List.of(), List.of(), true,
                    UnDocumento.CUALQUIERA, false);
        }

        private static ClientDocumentContactsPort.DocumentContactsOf contactos(String telefono, String correo) {
            return new ClientDocumentContactsPort.DocumentContactsOf(List.of(telefono), List.of(correo));
        }

        @Test
        @DisplayName("con alcance de otro cliente, el informe cerrado no existe y no se piden los contactos de nadie")
        void documentoAjeno() {
            ServiceReport reporte = cerradoDeLaOrden();
            estubarReporte(reporte);
            ReadScope deOtro = ReadScope.ofClients(List.of(UUID.randomUUID()));
            lenient().when(clientDocumentContactsPort.contactsOf(any()))
                    .thenReturn(Optional.of(contactos("6010000000", "otro@ejemplo.test")));

            assertThatThrownBy(() -> service.document(reporte.getId(), deOtro))
                    .isInstanceOf(ServiceReportNotFoundException.class);
            verify(clientDocumentContactsPort, never()).contactsOf(any());
        }

        @Test
        @DisplayName("con alcance de otro cliente, el PDF del informe cerrado no existe, no se convierte ni pide contactos")
        void pdfAjeno() {
            ServiceReport reporte = cerradoDeLaOrden();
            estubarReporte(reporte);
            ReadScope deOtro = ReadScope.ofClients(List.of(UUID.randomUUID()));
            lenient().when(clientDocumentContactsPort.contactsOf(any()))
                    .thenReturn(Optional.of(contactos("6010000000", "otro@ejemplo.test")));
            lenient().when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            assertThatThrownBy(() -> service.pdf(reporte.getId(), deOtro))
                    .isInstanceOf(ServiceReportNotFoundException.class);
            verify(clientDocumentContactsPort, never()).contactsOf(any());
            verify(reportPdfPort, never()).render(any());
        }

        @Test
        @DisplayName("el ZIP de la orden de otro cliente falla antes de pedir contactos")
        void zipAjeno() {
            ReadScope deOtro = ReadScope.ofClients(List.of(UUID.randomUUID()));
            when(workOrderServicePort.findById(ORDEN, deOtro)).thenThrow(new WorkOrderNotFoundException(ORDEN));
            lenient().when(serviceReportPersistencePort.findByWorkOrder(ORDEN))
                    .thenReturn(List.of(cerradoDeLaOrden()));
            lenient().when(clientDocumentContactsPort.contactsOf(any()))
                    .thenReturn(Optional.of(contactos("6010000000", "otro@ejemplo.test")));
            lenient().when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            assertThatThrownBy(() -> service.pdfsOfWorkOrder(ORDEN, deOtro))
                    .isInstanceOf(WorkOrderNotFoundException.class);
            verify(clientDocumentContactsPort, never()).contactsOf(any());
            verify(reportPdfPort, never()).render(any());
        }

        @Test
        @DisplayName("los contactos de hoy son los del cliente de la orden del informe, también con alcance acotado a él")
        void elClienteDeLaOrden() {
            WorkOrder orden = unaOrdenEnEjecucion();
            UUID suCliente = orden.getIdCliente();
            when(workOrderServicePort.findById(ORDEN, ReadScope.unrestricted())).thenReturn(orden);
            ServiceReport reporte = cerradoDeLaOrden();
            estubarReporte(reporte);
            // Cualquier otro cliente daria otros contactos: si se preguntara por el equivocado, se veria.
            lenient().when(clientDocumentContactsPort.contactsOf(any()))
                    .thenReturn(Optional.of(contactos("6019999999", "ajeno@ejemplo.test")));
            when(clientDocumentContactsPort.contactsOf(eq(suCliente)))
                    .thenReturn(Optional.of(contactos("6011111111", "suyo@ejemplo.test")));

            ReportDocumentView vista = service.document(reporte.getId(), ReadScope.ofClients(List.of(suCliente)));

            assertThat(vista.documento().cliente().telefonos()).containsExactly("6011111111");
            assertThat(vista.documento().cliente().correosVisibles()).containsExactly("suyo@ejemplo.test");
            verify(clientDocumentContactsPort).contactsOf(eq(suCliente));
            verify(clientDocumentContactsPort, never()).contactsOf(org.mockito.ArgumentMatchers.argThat(
                    id -> !suCliente.equals(id)));
        }

        @Test
        @DisplayName("la memoria de los contactos vive lo que una llamada: la siguiente descarga ve la eleccion nueva")
        void laMemoriaNoPasaDeUnaLlamadaAOtra() {
            ServiceReport reporte = cerradoDeLaOrden();
            estubarReporte(reporte);
            when(clientDocumentContactsPort.contactsOf(any())).thenReturn(
                    Optional.of(contactos("6011111111", "antes@ejemplo.test")),
                    Optional.of(contactos("6012222222", "despues@ejemplo.test")),
                    Optional.of(contactos("6013333333", "luego@ejemplo.test")));
            when(reportPdfPort.render(any())).thenReturn(new byte[] {1});

            ReportDocumentView primera = service.document(reporte.getId(), ReadScope.unrestricted());
            ReportDocumentView segunda = service.document(reporte.getId(), ReadScope.unrestricted());
            service.pdf(reporte.getId(), ReadScope.unrestricted());

            assertThat(primera.documento().cliente().telefonos()).containsExactly("6011111111");
            assertThat(segunda.documento().cliente().telefonos()).containsExactly("6012222222");
            assertThat(segunda.documento().cliente().correosVisibles()).containsExactly("despues@ejemplo.test");
            ArgumentCaptor<ReportSheet> hoja = ArgumentCaptor.forClass(ReportSheet.class);
            verify(reportPdfPort).render(hoja.capture());
            assertThat(hoja.getValue().cliente().telefono()).contains("6013333333").doesNotContain("6012222222");
        }
    }
}

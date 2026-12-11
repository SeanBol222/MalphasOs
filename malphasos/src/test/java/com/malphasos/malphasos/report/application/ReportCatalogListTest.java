package com.malphasos.malphasos.report.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentTypeServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.MetrologyCatalogServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ModelServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ProtocolServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.equipment.domain.equipment.Equipment;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.model.Model;
import com.malphasos.malphasos.equipment.domain.model.TechnicalSheet;
import com.malphasos.malphasos.report.application.calibration.UnaPlantilla;
import com.malphasos.malphasos.report.application.model.ReportCatalog;
import com.malphasos.malphasos.report.application.services.serviceReport.ReportDocumentComposer;
import com.malphasos.malphasos.report.application.services.serviceReport.ServiceReportService;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSnapshots;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderServicePort;
import com.malphasos.malphasos.workorder.domain.workOrder.ExecutionState;
import com.malphasos.malphasos.workorder.domain.workOrder.Periodicity;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * El catálogo de una lista de reportes (2026-12-10): lo que pide {@code GET /reports} para cada uno. Con el
 * compositor de verdad, porque lo que se prueba es cuántas veces se consulta lo que se repite entre reportes —la
 * orden y la plantilla del tipo—, y eso pasa entre el servicio y el compositor.
 *
 * <p>Antes, una lista de cuarenta borradores de una orden de calibración leía cuarenta veces la orden y cuarenta la
 * plantilla, y fotografiaba la plantilla de cada uno con el símbolo de cada unidad: una unidad que faltaba dejaba la
 * lista entera en un 404.
 */
@ExtendWith(MockitoExtension.class)
class ReportCatalogListTest {

    private static final UUID TIPO = UUID.randomUUID();
    private static final UUID MODELO = UUID.randomUUID();
    private static final UUID EQUIPO_CATALOGO = UUID.randomUUID();

    @Mock private WorkOrderServicePort workOrderServicePort;
    @Mock private ClientEquipmentServicePort clientEquipmentServicePort;
    @Mock private ModelServicePort modelServicePort;
    @Mock private EquipmentServicePort equipmentServicePort;
    @Mock private EquipmentTypeServicePort equipmentTypeServicePort;
    @Mock private ProtocolServicePort protocolServicePort;
    @Mock private ReferenceStandardServicePort referenceStandardServicePort;
    @Mock private CalibrationTemplateServicePort calibrationTemplateServicePort;
    @Mock private MetrologyCatalogServicePort metrologyCatalogServicePort;

    @InjectMocks private ServiceReportService service;

    @BeforeEach
    void conElCompositorDeVerdad() {
        ReportDocumentComposer compositor = new ReportDocumentComposer(workOrderServicePort, null, null, null, null,
                protocolServicePort, referenceStandardServicePort, calibrationTemplateServicePort,
                new CalibrationSnapshots(metrologyCatalogServicePort));
        ReflectionTestUtils.setField(service, "reportDocumentComposer", compositor);

        // Cada equipo de la lista es otra unidad, del mismo tipo.
        when(clientEquipmentServicePort.findById(any(), eq(ReadScope.unrestricted()))).thenAnswer(invocacion ->
                ClientEquipment.rehydrate(invocacion.getArgument(0), "SN-1", MODELO, UUID.randomUUID(), null, null,
                        null, null, null, true));
        when(modelServicePort.findById(MODELO)).thenReturn(
                Model.rehydrate(MODELO, "Modelo", null, UUID.randomUUID(), EQUIPO_CATALOGO, TechnicalSheet.EMPTY, true));
        when(equipmentServicePort.findById(EQUIPO_CATALOGO)).thenReturn(
                Equipment.rehydrate(EQUIPO_CATALOGO, TIPO, UUID.randomUUID(), true));
        when(equipmentTypeServicePort.findById(TIPO)).thenReturn(EquipmentType.rehydrate(TIPO, "Incubadora",
                "Definicion", "Cuidados", "Electronica", null, null, List.of(), true));
        when(calibrationTemplateServicePort.templateOf(TIPO)).thenReturn(UnaPlantilla.completa());

        // La unidad de la plantilla ya no existe: si algo la fotografiara, la lista caería en un 404. Leniente porque
        // está para que no sea esto lo que pase.
        lenient().when(metrologyCatalogServicePort.findUnitById(any()))
                .thenAnswer(invocacion -> {
                    throw new MeasurementUnitNotFoundException(invocacion.getArgument(0));
                });
    }

    private static WorkOrder deCalibracion(UUID id) {
        return WorkOrder.rehydrate(id, UUID.randomUUID(), UUID.randomUUID(), LocalDate.of(2026, 12, 1),
                Periodicity.ANUAL, ServiceType.CALIBRACION, ExecutionState.EN_EJECUCION, UUID.randomUUID(), true);
    }

    private static List<ServiceReport> borradores(UUID orden, int cuantos) {
        return IntStream.range(0, cuantos).mapToObj(i -> ServiceReport.open(orden, UUID.randomUUID())).toList();
    }

    @Test
    @DisplayName("cuarenta borradores de una orden de calibracion leen la orden una vez y la plantilla una vez, sin fotografiarla")
    void cuarentaReportesUnaOrden() {
        UUID orden = UUID.randomUUID();
        when(workOrderServicePort.findById(orden, ReadScope.unrestricted())).thenReturn(deCalibracion(orden));

        List<ReportCatalog> catalogos = service.catalogsOf(borradores(orden, 40));

        assertThat(catalogos).hasSize(40).allSatisfy(catalogo -> {
            assertThat(catalogo.deCalibracion()).isTrue();
            assertThat(catalogo.calibracion()).isNull();
        });
        verify(workOrderServicePort, times(1)).findById(any(), any());
        verify(calibrationTemplateServicePort, times(1)).templateOf(any());
        verify(metrologyCatalogServicePort, never()).findUnitById(any());
    }

    @Test
    @DisplayName("una lista de dos ordenes lee cada una una vez, y cada reporte dice lo de la suya")
    void dosOrdenes() {
        UUID calibracion = UUID.randomUUID();
        UUID preventivo = UUID.randomUUID();
        when(workOrderServicePort.findById(calibracion, ReadScope.unrestricted()))
                .thenReturn(deCalibracion(calibracion));
        when(workOrderServicePort.findById(preventivo, ReadScope.unrestricted())).thenReturn(WorkOrder.rehydrate(
                preventivo, UUID.randomUUID(), UUID.randomUUID(), LocalDate.of(2026, 12, 1), Periodicity.ANUAL,
                ServiceType.PREVENTIVO, ExecutionState.EN_EJECUCION, UUID.randomUUID(), true));

        List<ReportCatalog> catalogos = service.catalogsOf(Stream.of(
                borradores(calibracion, 3), borradores(preventivo, 3), borradores(calibracion, 3))
                .flatMap(List::stream).toList());

        assertThat(catalogos).extracting(ReportCatalog::deCalibracion)
                .containsExactly(true, true, true, false, false, false, true, true, true);
        verify(workOrderServicePort, times(1)).findById(calibracion, ReadScope.unrestricted());
        verify(workOrderServicePort, times(1)).findById(preventivo, ReadScope.unrestricted());
    }

    @Test
    @DisplayName("un reporte suelto tampoco fotografia la plantilla: su respuesta solo dice si es de calibracion")
    void unoSuelto() {
        UUID orden = UUID.randomUUID();
        when(workOrderServicePort.findById(orden, ReadScope.unrestricted())).thenReturn(deCalibracion(orden));

        ReportCatalog catalogo = service.catalogOf(ServiceReport.open(orden, UUID.randomUUID()));

        assertThat(catalogo.deCalibracion()).isTrue();
        verify(metrologyCatalogServicePort, never()).findUnitById(any());
    }
}

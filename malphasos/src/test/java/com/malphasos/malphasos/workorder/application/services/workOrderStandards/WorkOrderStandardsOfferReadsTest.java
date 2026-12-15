package com.malphasos.malphasos.workorder.application.services.workOrderStandards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.MetrologyCatalogServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.VerificationStandardsServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.verificationStandards.VerificationStandards;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.workorder.application.model.WorkOrderStandardsOffer;
import com.malphasos.malphasos.workorder.application.model.WorkOrderStandardsOffer.CatalogOffer;
import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderServicePort;
import com.malphasos.malphasos.workorder.application.ports.output.WorkOrderReportsPort;
import com.malphasos.malphasos.workorder.application.ports.output.WorkOrderStandardsPersistencePort;
import com.malphasos.malphasos.workorder.domain.workOrder.ExecutionState;
import com.malphasos.malphasos.workorder.domain.workOrder.Periodicity;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Cuántas veces se lee el catálogo para pintar los patrones de una orden (2026-12-11). El servicio y el catálogo son
 * los de verdad, y lo que se cuenta son las llamadas a los puertos de {@code equipment}: la plantilla de un tipo que se
 * calibra y los patrones de sus parámetros se leen <b>una vez</b> por tipo, y en un mantenimiento la plantilla ni se
 * pregunta. Antes la plantilla se leía tres veces por tipo —dos de ellas dentro de la lectura de los patrones por
 * tipo— y los patrones de los parámetros, dos.
 */
class WorkOrderStandardsOfferReadsTest {

    private static final UUID ORDEN = UUID.randomUUID();
    private static final UUID MONITOR = UUID.randomUUID();
    private static final UUID BALANZA = UUID.randomUUID();
    private static final UUID EQUIPO_MONITOR = UUID.randomUUID();
    private static final UUID EQUIPO_BALANZA = UUID.randomUUID();
    private static final UUID MMHG = UUID.randomUUID();
    private static final UUID GRAMO = UUID.randomUUID();

    private final VerificationStandardsServicePort verificaciones = mock(VerificationStandardsServicePort.class);
    private final CalibrationParameterStandardsServicePort calibracion =
            mock(CalibrationParameterStandardsServicePort.class);
    private final CalibrationTemplateServicePort plantillas = mock(CalibrationTemplateServicePort.class);
    private final MetrologyCatalogServicePort metrologia = mock(MetrologyCatalogServicePort.class);
    private final ReferenceStandardServicePort patrones = mock(ReferenceStandardServicePort.class);
    private final WorkOrderStandardsPersistencePort guardados = mock(WorkOrderStandardsPersistencePort.class);
    private final WorkOrderServicePort ordenes = mock(WorkOrderServicePort.class);
    private final WorkOrderReportsPort reportes = mock(WorkOrderReportsPort.class);
    private final ClientEquipmentServicePort equipos = mock(ClientEquipmentServicePort.class);

    private final WorkOrderStandardsService service = new WorkOrderStandardsService(guardados, ordenes, reportes,
            equipos, patrones,
            new WorkOrderStandardsCatalog(verificaciones, calibracion, plantillas, metrologia, patrones,
                    Clock.system(ZoneId.of("America/Bogota"))),
            mock(EventDispatcherPort.class));

    private final CalibrationParameter presion = new CalibrationParameter(UUID.randomUUID(), "Presion", MMHG, 1, false,
            List.of());
    private final CalibrationParameter masa = new CalibrationParameter(UUID.randomUUID(), "Masa", GRAMO, 1, false,
            List.of());
    private final UUID simulador = UUID.randomUUID();
    private final UUID pesas = UUID.randomUUID();
    private final UUID deVerificacion = UUID.randomUUID();

    /** Una orden de ese servicio con un monitor y una balanza, los dos tipos con su plantilla declarada. */
    private void unaOrdenConDosTiposQueSeCalibran(ServiceType servicio) {
        when(ordenes.findById(ORDEN, ReadScope.unrestricted())).thenReturn(WorkOrder.rehydrate(ORDEN,
                UUID.randomUUID(), UUID.randomUUID(), LocalDate.now(), Periodicity.ANUAL, servicio,
                ExecutionState.EN_EJECUCION, UUID.randomUUID(), true));
        when(reportes.activeReports(ORDEN)).thenReturn(List.of(
                new WorkOrderReportsPort.ActiveReport(UUID.randomUUID(), EQUIPO_MONITOR, "ABC123", false),
                new WorkOrderReportsPort.ActiveReport(UUID.randomUUID(), EQUIPO_BALANZA, "DEF456", false)));
        when(equipos.equipmentTypesOf(List.of(EQUIPO_MONITOR, EQUIPO_BALANZA)))
                .thenReturn(Map.of(EQUIPO_MONITOR, MONITOR, EQUIPO_BALANZA, BALANZA));
        when(guardados.findByWorkOrder(ORDEN)).thenReturn(List.of());

        CalibrationTemplate delMonitor = CalibrationTemplate.rehydrate(UUID.randomUUID(), "Monitor",
                CalibrationFamily.TERMOMETRIA, true, "Comparacion directa", List.of(presion), List.of(MONITOR));
        CalibrationTemplate deLaBalanza = CalibrationTemplate.rehydrate(UUID.randomUUID(), "Balanza",
                CalibrationFamily.BALANZAS, true, "Pesada directa", List.of(masa), List.of(BALANZA));
        when(plantillas.templateOf(MONITOR)).thenReturn(delMonitor);
        when(plantillas.templateOf(BALANZA)).thenReturn(deLaBalanza);
        List<CalibrationParameterStandards> delParametroDelMonitor =
                List.of(CalibrationParameterStandards.rehydrate(presion.id(), List.of(simulador)));
        List<CalibrationParameterStandards> delParametroDeLaBalanza =
                List.of(CalibrationParameterStandards.rehydrate(masa.id(), List.of(pesas)));
        // Las dos lecturas dan lo mismo: lo que se cuenta es cuál se usa y cuántas veces, no qué devuelve.
        when(calibracion.standardsOfTemplate(delMonitor)).thenReturn(delParametroDelMonitor);
        when(calibracion.standardsOfTemplate(deLaBalanza)).thenReturn(delParametroDeLaBalanza);
        when(calibracion.standardsOf(MONITOR)).thenReturn(delParametroDelMonitor);
        when(calibracion.standardsOf(BALANZA)).thenReturn(delParametroDeLaBalanza);
        when(verificaciones.standardsOf(MONITOR)).thenReturn(
                List.of(VerificationStandards.rehydrate(UUID.randomUUID(), List.of(deVerificacion))));
        when(verificaciones.standardsOf(BALANZA)).thenReturn(List.of());
        when(metrologia.findUnitById(MMHG)).thenReturn(new MeasurementUnit(MMHG, UUID.randomUUID(), "mmHg",
                "milimetro de mercurio", true));
        when(metrologia.findUnitById(GRAMO)).thenReturn(new MeasurementUnit(GRAMO, UUID.randomUUID(), "g", "gramo",
                true));
    }

    @Test
    @DisplayName("la lista de una orden de calibracion con dos tipos que se calibran lee la plantilla y los patrones de"
            + " los parametros de cada tipo una sola vez")
    void unaLecturaPorTipo() {
        unaOrdenConDosTiposQueSeCalibran(ServiceType.CALIBRACION);

        List<WorkOrderStandardsOffer> ofertas = service.standardsWithAdmittedOf(ORDEN, ReadScope.unrestricted());

        // Lo que sale es lo de siempre: lo admitido de los dos lados y los parametros de cada tipo.
        assertThat(ofertas)
                .extracting(oferta -> oferta.patrones().getIdTipoEquipo(), oferta -> oferta.catalogo().admitidos(),
                        oferta -> oferta.catalogo().parametros().stream()
                                .map(parametro -> parametro.nombre() + " " + parametro.unidad() + " "
                                        + parametro.admitidos())
                                .toList())
                .containsExactlyInAnyOrder(
                        tuple(MONITOR, Set.of(deVerificacion, simulador), List.of("Presion mmHg " + Set.of(simulador))),
                        tuple(BALANZA, Set.of(pesas), List.of("Masa g " + Set.of(pesas))));
        // Y se lee una vez por tipo.
        verify(plantillas, times(1)).templateOf(MONITOR);
        verify(plantillas, times(1)).templateOf(BALANZA);
        verify(calibracion, times(2)).standardsOfTemplate(any());
        verify(calibracion, never()).standardsOf(any());
        verify(verificaciones, times(1)).standardsOf(MONITOR);
        verify(verificaciones, times(1)).standardsOf(BALANZA);
        verify(metrologia, times(1)).findUnitById(MMHG);
        verify(metrologia, times(1)).findUnitById(GRAMO);
    }

    @Test
    @DisplayName("la lista de una orden de mantenimiento no pregunta por la plantilla ni por los patrones de sus"
            + " parametros, aunque los tipos la tengan declarada")
    void elMantenimientoNoLeeLaPlantilla() {
        unaOrdenConDosTiposQueSeCalibran(ServiceType.PREVENTIVO);

        assertThat(service.standardsWithAdmittedOf(ORDEN, ReadScope.unrestricted()))
                .extracting(oferta -> oferta.patrones().getIdTipoEquipo(), oferta -> oferta.catalogo().admitidos(),
                        oferta -> oferta.catalogo().parametros())
                .containsExactlyInAnyOrder(
                        tuple(MONITOR, Set.of(deVerificacion), List.of()),
                        tuple(BALANZA, Set.of(), List.of()));
        verify(plantillas, never()).templateOf(any());
        verify(calibracion, never()).standardsOfTemplate(any());
        verify(calibracion, never()).standardsOf(any());
        verify(metrologia, never()).findUnitById(any());
    }

    @Test
    @DisplayName("lo que acompana a una asignacion lee la plantilla y los patrones de los parametros una vez, y no relee"
            + " lo que la orden lleva")
    void laRespuestaDeUnaAsignacion() {
        unaOrdenConDosTiposQueSeCalibran(ServiceType.CALIBRACION);

        CatalogOffer oferta = service.offerFor(ORDEN, MONITOR, ReadScope.unrestricted());

        assertThat(oferta.admitidos()).containsExactlyInAnyOrder(deVerificacion, simulador);
        assertThat(oferta.parametros()).extracting(parametro -> parametro.idParametro()).containsExactly(presion.id());
        verify(plantillas, times(1)).templateOf(MONITOR);
        verify(calibracion, times(1)).standardsOfTemplate(any());
        verify(calibracion, never()).standardsOf(any());
        verify(guardados, never()).find(any(), any());
        verify(guardados, never()).findByWorkOrder(any());
    }
}

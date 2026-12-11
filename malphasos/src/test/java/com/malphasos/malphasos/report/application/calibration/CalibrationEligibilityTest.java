package com.malphasos.malphasos.report.application.calibration;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationEligibility;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La regla única de cuándo un reporte es de calibración, probada rama por rama y sin dobles: las consultas llegan
 * como proveedores y aquí se cuentan, de modo que también se prueba el orden en que se hacen.
 */
@DisplayName("CalibrationEligibility: cuando un reporte es de calibracion")
class CalibrationEligibilityTest {

    private static final UUID ORDEN = UUID.randomUUID();
    private static final UUID EQUIPO = UUID.randomUUID();

    private final CalibrationTemplate plantilla = UnaPlantilla.completa();

    private Optional<CalibrationTemplate> decide(ServiceReport reporte, ServiceType servicio, CalibrationTemplate laPlantilla) {
        return CalibrationEligibility.templateFor(reporte, () -> servicio, () -> laPlantilla);
    }

    private static ServiceReport cerradoSinSeccion() {
        return ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.FINALIZADO, null, null, "Hecho",
                null, null, null, List.of(), null, null, List.of(), null, null, LocalDateTime.now(), List.of(),
                List.of(), true, null, false, null, null, null);
    }

    @Test
    @DisplayName("un borrador de una orden de calibracion con plantilla declarada lo es desde que existe")
    void borradorDeCalibracion() {
        assertThat(decide(ServiceReport.open(ORDEN, EQUIPO), ServiceType.CALIBRACION, plantilla)).contains(plantilla);
    }

    @Test
    @DisplayName("uno cerrado y sin seccion no lo es, aunque su orden sea de calibracion y el tipo tenga plantilla")
    void cerradoSinSeccionNoLoEs() {
        ServiceReport cerrado = cerradoSinSeccion();

        assertThat(cerrado.getEstado()).isEqualTo(ReportState.FINALIZADO);
        assertThat(cerrado.esDeCalibracion()).isFalse();
        assertThat(decide(cerrado, ServiceType.CALIBRACION, plantilla)).isEmpty();
    }

    @Test
    @DisplayName("uno cerrado con seccion si lo es, y no consulta la orden")
    void cerradoConSeccionLoEs() {
        ServiceReport cerrado = ServiceReport.rehydrate(UUID.randomUUID(), ORDEN, EQUIPO, ReportState.FINALIZADO, null,
                null, "Hecho", null, null, null, List.of(), null, null, List.of(), null, null, LocalDateTime.now(),
                List.of(), List.of(), true, null, false, null, null,
                new CalibrationRecord(AmbientConditions.empty(), List.of()));
        AtomicInteger consultasALaOrden = new AtomicInteger();

        Optional<CalibrationTemplate> decidida = CalibrationEligibility.templateFor(cerrado, () -> {
            consultasALaOrden.incrementAndGet();
            return ServiceType.PREVENTIVO;
        }, () -> plantilla);

        assertThat(decidida).contains(plantilla);
        assertThat(consultasALaOrden).hasValue(0);
    }

    @Test
    @DisplayName("un borrador de una orden que no es de calibracion no lo es")
    void ordenQueNoEsDeCalibracion() {
        assertThat(decide(ServiceReport.open(ORDEN, EQUIPO), ServiceType.PREVENTIVO, plantilla)).isEmpty();
        assertThat(decide(ServiceReport.open(ORDEN, EQUIPO), ServiceType.CORRECTIVO, plantilla)).isEmpty();
    }

    @Test
    @DisplayName("un borrador de calibracion cuyo tipo no declara plantilla sigue la verificacion")
    void tipoSinPlantilla() {
        CalibrationTemplate sinDeclarar = UnaPlantilla.vacia();

        assertThat(sinDeclarar.declarada()).isFalse();
        assertThat(decide(ServiceReport.open(ORDEN, EQUIPO), ServiceType.CALIBRACION, sinDeclarar)).isEmpty();
    }

    @Test
    @DisplayName("un reporte con seccion lo sigue siendo aunque el catalogo haya vaciado la plantilla")
    void conSeccionYPlantillaVaciada() {
        ServiceReport reporte = ServiceReport.open(ORDEN, EQUIPO);
        reporte.recordConditions(new AmbientConditions(new java.math.BigDecimal("20"), new java.math.BigDecimal("20.5"),
                new java.math.BigDecimal("55"), new java.math.BigDecimal("56"), null));
        CalibrationTemplate sinDeclarar = UnaPlantilla.vacia();

        assertThat(reporte.esDeCalibracion()).isTrue();
        assertThat(decide(reporte, ServiceType.PREVENTIVO, sinDeclarar)).contains(sinDeclarar);
    }
}

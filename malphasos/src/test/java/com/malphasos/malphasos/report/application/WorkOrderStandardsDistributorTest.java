package com.malphasos.malphasos.report.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.VerificationStandardsServicePort;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.report.application.calibration.UnaPlantilla;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import com.malphasos.malphasos.equipment.domain.verificationStandards.VerificationStandards;
import com.malphasos.malphasos.report.application.services.serviceReport.WorkOrderStandardsDistributor;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationStandard;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Cómo llegan a un reporte los patrones de su orden (V60): a cada verificación que el catálogo les permite,
 * marcados, y sin tocar lo puesto a mano. Con un reporte de verdad: lo que se prueba es dónde acaban.
 */
@ExtendWith(MockitoExtension.class)
class WorkOrderStandardsDistributorTest {

    private static final UUID TIPO = UUID.randomUUID();
    private static final UUID PRESION = UUID.randomUUID();
    private static final UUID FRECUENCIA = UUID.randomUUID();
    private static final UUID SIMULADOR = UUID.randomUUID();
    private static final UUID MANOMETRO = UUID.randomUUID();

    /** El 2026-12-10 en Bogota. */
    private static final LocalDate HOY = LocalDate.of(2026, 12, 10);
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-12-10T15:00:00Z"), ZoneId.of("America/Bogota"));

    @Mock private VerificationStandardsServicePort verificationStandardsServicePort;
    @Mock private CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort;
    @Mock private CalibrationTemplateServicePort calibrationTemplateServicePort;
    @Mock private ReferenceStandardServicePort referenceStandardServicePort;

    private WorkOrderStandardsDistributor distributor;

    @org.junit.jupiter.api.BeforeEach
    void elDistribuidor() {
        distributor = new WorkOrderStandardsDistributor(verificationStandardsServicePort,
                calibrationParameterStandardsServicePort, calibrationTemplateServicePort,
                referenceStandardServicePort, RELOJ);
    }

    /** Un monitor: el simulador vale para presión y frecuencia, el manómetro solo para presión. */
    private void unMonitor() {
        when(verificationStandardsServicePort.standardsOf(TIPO)).thenReturn(List.of(
                VerificationStandards.rehydrate(PRESION, List.of(SIMULADOR, MANOMETRO)),
                VerificationStandards.rehydrate(FRECUENCIA, List.of(SIMULADOR))));
    }

    private static ServiceReport unBorrador() {
        return ServiceReport.open(UUID.randomUUID(), UUID.randomUUID());
    }

    @Test
    @DisplayName("cada patron va a las verificaciones que el catalogo le permite, marcado desde la orden")
    void vanASuVerificacion() {
        unMonitor();
        ServiceReport reporte = unBorrador();

        distributor.apply(reporte, TIPO, ServiceType.PREVENTIVO, Set.of(MANOMETRO, SIMULADOR), Set.of());

        assertThat(reporte.patronesActivos())
                .extracting(VerificationStandard::idVerificacion, VerificationStandard::idEquipoPatron,
                        VerificationStandard::desdeOrden)
                .containsExactlyInAnyOrder(
                        tuple(PRESION, SIMULADOR, true),
                        tuple(PRESION, MANOMETRO, true),
                        tuple(FRECUENCIA, SIMULADOR, true));
    }

    @Test
    @DisplayName("quitar uno de la orden lo saca de donde llego por ella, y deja el puesto a mano")
    void quitarRespetaLoPuestoAMano() {
        ServiceReport reporte = unBorrador();
        reporte.receiveFromWorkOrder(PRESION, SIMULADOR);
        reporte.receiveFromWorkOrder(FRECUENCIA, SIMULADOR);
        reporte.useReferenceStandard(PRESION, MANOMETRO);

        // Sin poner nada no hace falta preguntar al catalogo: no se estuba.
        distributor.apply(reporte, TIPO, ServiceType.PREVENTIVO, Set.of(), Set.of(SIMULADOR, MANOMETRO));

        assertThat(reporte.patronesActivos())
                .extracting(VerificationStandard::idVerificacion, VerificationStandard::idEquipoPatron)
                .containsExactly(tuple(PRESION, MANOMETRO));
    }

    @Test
    @DisplayName("un patron que el catalogo ya no admite en ninguna verificacion no se pone")
    void sinVerificacionNoSePone() {
        unMonitor();
        ServiceReport reporte = unBorrador();

        distributor.apply(reporte, TIPO, ServiceType.PREVENTIVO, Set.of(UUID.randomUUID()), Set.of());

        assertThat(reporte.patronesActivos()).isEmpty();
    }

    // ---------------------------------------------------------------------------
    // La calibracion (lote 2, 2026-12-10)
    // ---------------------------------------------------------------------------

    /** Un tipo que se calibra en un parametro, con los patrones que el catalogo admite para el. */
    private CalibrationTemplate unaPlantilla(UUID... admitidos) {
        CalibrationTemplate plantilla = UnaPlantilla.soloExactitud();
        // Lenient: algunas pruebas son precisamente de que NO se consulte, y entonces es lo que rechazaria su ausencia.
        lenient().when(calibrationTemplateServicePort.templateOf(UnaPlantilla.TIPO)).thenReturn(plantilla);
        lenient().when(calibrationParameterStandardsServicePort.standardsOfTemplate(any())).thenReturn(List.of(
                CalibrationParameterStandards.rehydrate(plantilla.getParametros().getFirst().id(), List.of(admitidos))));

        return plantilla;
    }

    private ReferenceStandard unPatron(LocalDate vence, boolean activo, boolean conIncertidumbre) {
        ReferenceStandard patron = ReferenceStandard.rehydrate(UUID.randomUUID(), "Manometro patron", "Fluke", "S-1",
                "CAL-1", vence, ReferenceStandardSheet.VACIA, activo,
                conIncertidumbre
                        ? List.of(new StandardUncertainty(UnaPlantilla.UNIDAD, new BigDecimal("0.3"), new BigDecimal("2")))
                        : List.of());
        lenient().when(referenceStandardServicePort.findById(patron.getId())).thenReturn(patron);

        return patron;
    }

    private void alasCalibraciones(ServiceReport reporte, ReferenceStandard patron) {
        distributor.apply(reporte, UnaPlantilla.TIPO, ServiceType.CALIBRACION, Set.of(patron.getId()), Set.of());
    }

    @Test
    @DisplayName("en una orden de calibracion el patron va al parametro que lo admite, copiado y marcado desde la orden")
    void vaAlParametro() {
        ReferenceStandard patron = unPatron(HOY.plusYears(1), true, true);
        CalibrationTemplate plantilla = unaPlantilla(patron.getId());
        ServiceReport reporte = unBorrador();

        alasCalibraciones(reporte, patron);

        CalibrationStandardCopy copia = reporte.getCalibracion().parametro(plantilla.getParametros().getFirst().id())
                .orElseThrow().patron(patron.getId()).orElseThrow();
        assertThat(copia.desdeOrden()).isTrue();
        assertThat(copia.incertidumbre()).isEqualByComparingTo("0.3");
        assertThat(copia.factorCobertura()).isEqualByComparingTo("2");
        assertThat(copia.copiado()).isEqualTo(HOY);
        assertThat(reporte.patronesActivos()).describedAs("nada va a las verificaciones").isEmpty();
    }

    @Test
    @DisplayName("el ultimo dia de vigencia todavia llega: vence al terminar el dia")
    void elUltimoDia() {
        ReferenceStandard patron = unPatron(HOY, true, true);
        unaPlantilla(patron.getId());
        ServiceReport reporte = unBorrador();

        alasCalibraciones(reporte, patron);

        assertThat(reporte.esDeCalibracion()).isTrue();
    }

    @Test
    @DisplayName("uno vencido, retirado o sin incertidumbre en la unidad no llega: el ingeniero lo elige si lo necesita")
    void losQueNoCumplenNoLlegan() {
        ReferenceStandard vencido = unPatron(HOY.minusDays(1), true, true);
        ReferenceStandard retirado = unPatron(HOY.plusYears(1), false, true);
        ReferenceStandard sinU = unPatron(HOY.plusYears(1), true, false);
        unaPlantilla(vencido.getId(), retirado.getId(), sinU.getId());
        ServiceReport reporte = unBorrador();

        distributor.apply(reporte, UnaPlantilla.TIPO, ServiceType.CALIBRACION,
                Set.of(vencido.getId(), retirado.getId(), sinU.getId()), Set.of());

        assertThat(reporte.esDeCalibracion()).isFalse();
    }

    @Test
    @DisplayName("uno que declara incertidumbre solo en otra unidad no llega: sin U en la del parametro no hay calculo")
    void incertidumbreEnOtraUnidadNoLlega() {
        ReferenceStandard enOtraUnidad = ReferenceStandard.rehydrate(UUID.randomUUID(), "Patron", "Fluke", "S-9",
                "CAL-9", HOY.plusYears(1), ReferenceStandardSheet.VACIA, true,
                List.of(new StandardUncertainty(UUID.randomUUID(), new BigDecimal("0.3"), new BigDecimal("2"))));
        lenient().when(referenceStandardServicePort.findById(enOtraUnidad.getId())).thenReturn(enOtraUnidad);
        unaPlantilla(enOtraUnidad.getId());
        ServiceReport reporte = unBorrador();

        alasCalibraciones(reporte, enOtraUnidad);

        assertThat(reporte.esDeCalibracion()).isFalse();
    }

    @Test
    @DisplayName("un patron que el catalogo no admite en ese parametro no llega")
    void noAdmitidoNoLlega() {
        ReferenceStandard patron = unPatron(HOY.plusYears(1), true, true);
        unaPlantilla(UUID.randomUUID());
        ServiceReport reporte = unBorrador();

        alasCalibraciones(reporte, patron);

        assertThat(reporte.esDeCalibracion()).isFalse();
    }

    @Test
    @DisplayName("el mismo patron en una orden preventiva no va a los parametros: se sigue por las verificaciones")
    void preventivoNoVaALosParametros() {
        ReferenceStandard patron = unPatron(HOY.plusYears(1), true, true);
        when(verificationStandardsServicePort.standardsOf(UnaPlantilla.TIPO)).thenReturn(List.of(
                VerificationStandards.rehydrate(PRESION, List.of(patron.getId()))));
        ServiceReport reporte = unBorrador();

        distributor.apply(reporte, UnaPlantilla.TIPO, ServiceType.PREVENTIVO, Set.of(patron.getId()), Set.of());

        assertThat(reporte.esDeCalibracion()).isFalse();
        assertThat(reporte.patronesActivos()).extracting(VerificationStandard::idVerificacion).containsExactly(PRESION);
    }

    @Test
    @DisplayName("una orden de calibracion de un tipo sin plantilla sigue por las verificaciones")
    void sinPlantillaSigueLasVerificaciones() {
        ReferenceStandard patron = unPatron(HOY.plusYears(1), true, true);
        when(calibrationTemplateServicePort.templateOf(UnaPlantilla.TIPO)).thenReturn(UnaPlantilla.vacia());
        when(verificationStandardsServicePort.standardsOf(UnaPlantilla.TIPO)).thenReturn(List.of(
                VerificationStandards.rehydrate(PRESION, List.of(patron.getId()))));
        ServiceReport reporte = unBorrador();

        alasCalibraciones(reporte, patron);

        assertThat(reporte.esDeCalibracion()).isFalse();
        assertThat(reporte.patronesActivos()).hasSize(1);
    }

    @Test
    @DisplayName("un reporte que ya tiene lecturas de verificacion no recibe patrones de calibracion: no se mezclan")
    void conVerificacionNoSeMezcla() {
        ReferenceStandard patron = unPatron(HOY.plusYears(1), true, true);
        unaPlantilla(patron.getId());
        ServiceReport reporte = unBorrador();
        reporte.recordVerification(List.of(VerificationReading.of(
                UUID.randomUUID(), UUID.randomUUID(), 1, BigDecimal.ONE, BigDecimal.ONE)));

        alasCalibraciones(reporte, patron);

        assertThat(reporte.esDeCalibracion()).isFalse();
    }

    @Test
    @DisplayName("un reporte de calibracion no recibe patrones de verificacion de la orden, ni de un tipo sin plantilla")
    void calibracionNoRecibeVerificacion() {
        ReferenceStandard patron = unPatron(HOY.plusYears(1), true, true);
        unaPlantilla(patron.getId());
        ServiceReport reporte = unBorrador();
        alasCalibraciones(reporte, patron);
        when(calibrationTemplateServicePort.templateOf(UnaPlantilla.TIPO)).thenReturn(UnaPlantilla.vacia());
        lenient().when(verificationStandardsServicePort.standardsOf(UnaPlantilla.TIPO)).thenReturn(List.of(
                VerificationStandards.rehydrate(PRESION, List.of(patron.getId()))));

        distributor.apply(reporte, UnaPlantilla.TIPO, ServiceType.CALIBRACION, Set.of(patron.getId()), Set.of());

        assertThat(reporte.patronesActivos()).isEmpty();
    }

    @Test
    @DisplayName("quitar uno de la orden lo saca del parametro si llego por ella, y deja el que el ingeniero puso")
    void quitarDelParametro() {
        ReferenceStandard deLaOrden = unPatron(HOY.plusYears(1), true, true);
        ReferenceStandard aMano = unPatron(HOY.plusYears(1), true, true);
        CalibrationTemplate plantilla = unaPlantilla(deLaOrden.getId(), aMano.getId());
        ServiceReport reporte = unBorrador();
        alasCalibraciones(reporte, deLaOrden);
        UUID parametro = plantilla.getParametros().getFirst().id();
        reporte.useCalibrationStandard(parametro, UnaPlantilla.UNIDAD,
                com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationStandardCopies
                        .copyOf(aMano, aMano.getIncertidumbres().getFirst(), HOY, false));

        distributor.apply(reporte, UnaPlantilla.TIPO, ServiceType.CALIBRACION, Set.of(),
                Set.of(deLaOrden.getId(), aMano.getId()));

        assertThat(reporte.getCalibracion().parametro(parametro).orElseThrow().patrones())
                .extracting(CalibrationStandardCopy::id).containsExactly(aMano.getId());
    }

    @Test
    @DisplayName("repartir dos veces lo mismo no cambia nada")
    void repartirDosVeces() {
        ReferenceStandard patron = unPatron(HOY.plusYears(1), true, true);
        unaPlantilla(patron.getId());
        ServiceReport reporte = unBorrador();
        alasCalibraciones(reporte, patron);
        reporte.pullEvents();

        alasCalibraciones(reporte, patron);

        assertThat(reporte.pullEvents()).isEmpty();
    }
}

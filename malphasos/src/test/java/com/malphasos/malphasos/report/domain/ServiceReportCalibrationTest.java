package com.malphasos.malphasos.report.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeCheck;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.VerificationReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportConditionsRecordedEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportParameterCalibratedEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportStandardChosenEvent;
import com.malphasos.malphasos.report.domain.serviceReport.events.ServiceReportStandardRemovedEvent;
import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** La sección de calibración del agregado: condiciones, lecturas por parámetro y patrones con su copia. */
class ServiceReportCalibrationTest {

    private static final UUID PARAMETRO = UUID.randomUUID();
    private static final UUID OTRO_PARAMETRO = UUID.randomUUID();
    private static final UUID UNIDAD = UUID.randomUUID();
    private static final UUID PUNTO = UUID.randomUUID();
    private static final UUID PATRON = UUID.randomUUID();

    private static ServiceReport unReporte() {
        ServiceReport reporte = ServiceReport.open(UUID.randomUUID(), UUID.randomUUID());
        reporte.pullEvents();

        return reporte;
    }

    private static AmbientConditions condiciones() {
        return new AmbientConditions(
                new BigDecimal("20.1"), new BigDecimal("20.3"), new BigDecimal("55"), new BigDecimal("56"), null);
    }

    private static CalibrationStandardCopy unPatron(UUID id, String incertidumbre) {
        return new CalibrationStandardCopy(id, UNIDAD, false, LocalDate.of(2026, 12, 1), "Termometro patron", "Fluke",
                "S-1", "CAL-9", LocalDate.of(2027, 6, 1), null, "TP-01", null, "0.01", null, null,
                new BigDecimal(incertidumbre), new BigDecimal("2"));
    }

    /** Un patron copiado en otra unidad que la del parametro de hoy. */
    private static CalibrationStandardCopy unPatronEn(UUID unidad, UUID id, String incertidumbre) {
        CalibrationStandardCopy base = unPatron(id, incertidumbre);

        return new CalibrationStandardCopy(base.id(), unidad, false, base.copiado(), base.nombre(), base.marca(),
                base.serie(), base.certificado(), base.vencimiento(), base.modelo(), base.codigoInterno(), base.rango(),
                base.resolucion(), base.fechaCalibracion(), base.empresaCalibradora(), base.incertidumbre(),
                base.factorCobertura());
    }

    private static PointRecord unPunto(UUID punto, String... valores) {
        java.util.ArrayList<PointReading> lecturas = new java.util.ArrayList<>();
        for (int i = 0; i < valores.length; i++) {
            lecturas.add(new PointReading(i + 1, new BigDecimal(valores[i])));
        }

        return new PointRecord(punto, null, lecturas);
    }

    private static List<String> tiposDe(ServiceReport reporte) {
        return reporte.pullEvents().stream().map(DomainEvent::metadata).map(m -> m.eventType()).toList();
    }

    @Nested
    @DisplayName("Las condiciones ambientales")
    class Condiciones {

        @Test
        @DisplayName("registrarlas pone al reporte en modo calibracion y emite un evento")
        void entraEnModoCalibracion() {
            ServiceReport reporte = unReporte();

            assertThat(reporte.esDeCalibracion()).isFalse();
            reporte.recordConditions(condiciones());

            assertThat(reporte.esDeCalibracion()).isTrue();
            assertThat(reporte.getCalibracion().condiciones()).isEqualTo(condiciones());
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportConditionsRecordedEvent.TYPE);
        }

        @Test
        @DisplayName("registrar las mismas otra vez no emite evento")
        void igualesNoEmiten() {
            ServiceReport reporte = unReporte();
            reporte.recordConditions(condiciones());
            reporte.pullEvents();

            reporte.recordConditions(condiciones());

            assertThat(reporte.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("el mismo numero con otra escala no es un cambio")
        void laEscalaNoCuenta() {
            ServiceReport reporte = unReporte();
            reporte.recordConditions(condiciones());
            reporte.pullEvents();

            reporte.recordConditions(new AmbientConditions(
                    new BigDecimal("20.100"), new BigDecimal("20.30"), new BigDecimal("55.0"), new BigDecimal("56"), null));

            assertThat(reporte.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("cambiar un valor emite otro evento, y la presion es opcional")
        void cambiar() {
            ServiceReport reporte = unReporte();
            reporte.recordConditions(condiciones());
            reporte.pullEvents();

            reporte.recordConditions(new AmbientConditions(
                    new BigDecimal("20.1"), new BigDecimal("20.3"), new BigDecimal("55"), new BigDecimal("56"),
                    new BigDecimal("1013")));

            assertThat(tiposDe(reporte)).containsExactly(ServiceReportConditionsRecordedEvent.TYPE);
            assertThat(reporte.getCalibracion().condiciones().presion()).isEqualByComparingTo("1013");
        }

        @Test
        @DisplayName("se admiten a medias en un borrador: faltantes dice cuales faltan")
        void aMedias() {
            AmbientConditions parciales =
                    new AmbientConditions(new BigDecimal("20"), null, new BigDecimal("55"), null, null);
            ServiceReport reporte = unReporte();

            reporte.recordConditions(parciales);

            assertThat(parciales.completa()).isFalse();
            assertThat(parciales.faltantes()).containsExactly("temperatura final", "humedad final");
            assertThat(condiciones().completa()).isTrue();
        }

        @Test
        @DisplayName("la humedad esta entre 0 y 100 y la presion es positiva")
        void rangos() {
            assertThatIllegalArgumentException().isThrownBy(() -> new AmbientConditions(
                    null, null, new BigDecimal("101"), null, null));
            assertThatIllegalArgumentException().isThrownBy(() -> new AmbientConditions(
                    null, null, null, new BigDecimal("-1"), null));
            assertThatIllegalArgumentException().isThrownBy(() -> new AmbientConditions(
                    null, null, null, null, BigDecimal.ZERO)).withMessage("La presión es mayor que cero");
        }

        @Test
        @DisplayName("no se registran en un reporte que ya tiene lecturas de verificacion")
        void noConLecturasDeVerificacion() {
            ServiceReport reporte = unReporte();
            reporte.recordVerification(List.of(VerificationReading.of(
                    UUID.randomUUID(), UUID.randomUUID(), 1, BigDecimal.ONE, BigDecimal.ONE)));

            assertThatIllegalStateException().isThrownBy(() -> reporte.recordConditions(condiciones()));
        }

        @Test
        @DisplayName("no se registran en un reporte que ya tiene patrones de verificacion")
        void noConPatronesDeVerificacion() {
            ServiceReport reporte = unReporte();
            reporte.useReferenceStandard(UUID.randomUUID(), UUID.randomUUID());

            assertThatIllegalStateException().isThrownBy(() -> reporte.recordConditions(condiciones()));
        }

        @Test
        @DisplayName("no se registran en un reporte cerrado")
        void noEnUnCerrado() {
            ServiceReport reporte = unReporte();
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null), new IntakeCheck(IntakeState.CONFORME, null),
                    List.of());
            reporte.fill(null, null, "Hecho", null, ServiceResult.OPERATIVO);
            reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.now());

            assertThatIllegalStateException().isThrownBy(() -> reporte.recordConditions(condiciones()))
                    .withMessageContaining("cerrado");
        }
    }

    @Nested
    @DisplayName("Un reporte de calibracion no lleva verificacion")
    class SinVerificacion {

        @Test
        @DisplayName("con la seccion, registrar lecturas de verificacion se rechaza")
        void lecturas() {
            ServiceReport reporte = unReporte();
            reporte.recordConditions(condiciones());

            assertThatIllegalStateException().isThrownBy(() -> reporte.recordVerification(List.of(
                    VerificationReading.of(UUID.randomUUID(), UUID.randomUUID(), 1, BigDecimal.ONE, BigDecimal.ONE))));
        }

        @Test
        @DisplayName("con la seccion, elegir un patron de verificacion se rechaza, venga de donde venga")
        void patrones() {
            ServiceReport reporte = unReporte();
            reporte.recordConditions(condiciones());

            assertThatIllegalStateException()
                    .isThrownBy(() -> reporte.useReferenceStandard(UUID.randomUUID(), UUID.randomUUID()));
            assertThatIllegalStateException()
                    .isThrownBy(() -> reporte.receiveFromWorkOrder(UUID.randomUUID(), UUID.randomUUID()));
        }
    }

    @Nested
    @DisplayName("Las lecturas de un parametro")
    class Lecturas {

        @Test
        @DisplayName("se registran con su resolucion, entran en modo calibracion y emiten un evento")
        void registra() {
            ServiceReport reporte = unReporte();

            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"),
                    List.of(unPunto(PUNTO, "20.1", "20.2")));

            ParameterRecord parametro = reporte.getCalibracion().parametro(PARAMETRO).orElseThrow();
            assertThat(parametro.resolucion()).isEqualByComparingTo("0.1");
            assertThat(parametro.idUnidad()).isEqualTo(UNIDAD);
            assertThat(parametro.punto(PUNTO).orElseThrow().valores()).hasSize(2);
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportParameterCalibratedEvent.TYPE);
        }

        @Test
        @DisplayName("mandar la tabla otra vez sustituye lo anterior y no deja puntos viejos")
        void sustituye() {
            ServiceReport reporte = unReporte();
            UUID otroPunto = UUID.randomUUID();
            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"),
                    List.of(unPunto(PUNTO, "20.1"), unPunto(otroPunto, "30.0")));
            reporte.pullEvents();

            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"), List.of(unPunto(PUNTO, "20.4")));

            ParameterRecord parametro = reporte.getCalibracion().parametro(PARAMETRO).orElseThrow();
            assertThat(parametro.puntos()).hasSize(1);
            assertThat(parametro.punto(PUNTO).orElseThrow().valores().get(0)).isEqualByComparingTo("20.4");
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportParameterCalibratedEvent.TYPE);
        }

        @Test
        @DisplayName("registrar exactamente lo mismo no emite evento, aunque la escala sea otra")
        void igualesNoEmiten() {
            ServiceReport reporte = unReporte();
            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"), List.of(unPunto(PUNTO, "20.1")));
            reporte.pullEvents();

            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.10"), List.of(unPunto(PUNTO, "20.10")));

            assertThat(reporte.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("cambiar solo la resolucion es un cambio")
        void laResolucionCuenta() {
            ServiceReport reporte = unReporte();
            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"), List.of(unPunto(PUNTO, "20.1")));
            reporte.pullEvents();

            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.01"), List.of(unPunto(PUNTO, "20.1")));

            assertThat(tiposDe(reporte)).containsExactly(ServiceReportParameterCalibratedEvent.TYPE);
        }

        @Test
        @DisplayName("sin resolucion no se registra nada, tampoco sin lecturas, y el reporte no cambia (2026-12-11)")
        void sinResolucionNiLecturas() {
            ServiceReport reporte = unReporte();

            assertThatIllegalArgumentException()
                    .isThrownBy(() -> reporte.recordCalibration(PARAMETRO, UNIDAD, null, List.of()))
                    .withMessageContaining("resolución del equipo es obligatoria");
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> reporte.recordCalibration(PARAMETRO, UNIDAD, null, null));
            assertThat(reporte.getCalibracion()).isNull();
            assertThat(reporte.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("la resolucion sola se guarda, sin lecturas, y emite un evento (2026-12-11)")
        void soloLaResolucion() {
            ServiceReport reporte = unReporte();

            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"), List.of());

            ParameterRecord parametro = reporte.getCalibracion().parametro(PARAMETRO).orElseThrow();
            assertThat(parametro.resolucion()).isEqualByComparingTo("0.1");
            assertThat(parametro.puntos()).isEmpty();
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportParameterCalibratedEvent.TYPE);

            // Lo mismo dicho sin lista tampoco lleva lecturas.
            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.2"), null);
            assertThat(reporte.getCalibracion().parametro(PARAMETRO).orElseThrow().puntos()).isEmpty();
        }

        @Test
        @DisplayName("sin puntos se borran todas las lecturas, tambien las del patron; la resolucion y los patrones se"
                + " quedan (2026-12-11)")
        void vaciarLaTabla() {
            ServiceReport reporte = unReporte();
            UUID libre = UUID.randomUUID();
            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));
            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"), List.of(unPunto(PUNTO, "20.1", "20.2"),
                    new PointRecord(libre, new BigDecimal("19.4"), List.of())));
            reporte.pullEvents();

            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"), List.of());

            ParameterRecord parametro = reporte.getCalibracion().parametro(PARAMETRO).orElseThrow();
            assertThat(parametro.puntos()).isEmpty();
            assertThat(parametro.punto(libre)).isEmpty();
            assertThat(parametro.resolucion()).isEqualByComparingTo("0.1");
            assertThat(parametro.patron(PATRON)).isPresent();
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportParameterCalibratedEvent.TYPE);
        }

        @Test
        @DisplayName("vaciar otra vez una tabla ya vacia no emite evento")
        void vaciarDosVeces() {
            ServiceReport reporte = unReporte();
            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"), List.of());
            reporte.pullEvents();

            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.10"), List.of());

            assertThat(reporte.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("tampoco se vacia una tabla en un reporte cerrado")
        void noSeVaciaEnUnCerrado() {
            ServiceReport reporte = unReporte();
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null), new IntakeCheck(IntakeState.CONFORME, null),
                    List.of());
            reporte.fill(null, null, "Hecho", null, ServiceResult.OPERATIVO);
            reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.now());

            assertThatIllegalStateException()
                    .isThrownBy(() -> reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"), List.of()))
                    .withMessageContaining("cerrado");
            assertThat(reporte.getCalibracion()).isNull();
        }

        @Test
        @DisplayName("la resolucion es obligatoria y mayor que cero")
        void resolucionObligatoria() {
            ServiceReport reporte = unReporte();

            assertThatIllegalArgumentException().isThrownBy(
                    () -> reporte.recordCalibration(PARAMETRO, UNIDAD, null, List.of(unPunto(PUNTO, "1"))));
            assertThatIllegalArgumentException().isThrownBy(() -> reporte.recordCalibration(
                    PARAMETRO, UNIDAD, BigDecimal.ZERO, List.of(unPunto(PUNTO, "1"))));
        }

        @Test
        @DisplayName("un punto no puede estar dos veces ni repetir el numero de una lectura")
        void duplicados() {
            ServiceReport reporte = unReporte();

            assertThatIllegalArgumentException().isThrownBy(() -> reporte.recordCalibration(PARAMETRO, UNIDAD,
                    new BigDecimal("0.1"), List.of(unPunto(PUNTO, "1"), unPunto(PUNTO, "2"))));
            assertThatIllegalArgumentException().isThrownBy(() -> new PointRecord(PUNTO, null,
                    List.of(new PointReading(1, BigDecimal.ONE), new PointReading(1, BigDecimal.TEN))));
        }

        @Test
        @DisplayName("la numeracion de las lecturas va de 1 a 100 y el valor es obligatorio")
        void lecturaInvalida() {
            assertThatIllegalArgumentException().isThrownBy(() -> new PointReading(0, BigDecimal.ONE));
            assertThatIllegalArgumentException().isThrownBy(() -> new PointReading(101, BigDecimal.ONE));
            assertThatIllegalArgumentException().isThrownBy(() -> new PointReading(1, null));
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new PointReading(1, new BigDecimal("1000000000")));
        }

        @Test
        @DisplayName("ocho cifras enteras justas: 99 999 999,999999 entra y 100 000 000 ya no, tampoco negativo")
        void ochoCifrasEnterasEnElBorde() {
            assertThat(new PointReading(1, new BigDecimal("99999999.999999")).valor())
                    .isEqualByComparingTo("99999999.999999");
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new PointReading(1, new BigDecimal("100000000")))
                    .withMessageContaining("8 cifras enteras");
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new PointReading(1, new BigDecimal("-100000000")));
        }

        @Test
        @DisplayName("un punto libre puede llevar solo la lectura del patron: se anota antes que las del equipo (V71)")
        void soloLaLecturaDelPatron() {
            ServiceReport reporte = unReporte();

            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"),
                    List.of(new PointRecord(PUNTO, new BigDecimal("19.4"), List.of())));

            PointRecord punto = reporte.getCalibracion().parametro(PARAMETRO).orElseThrow().punto(PUNTO).orElseThrow();
            assertThat(punto.lecturaPatron()).isEqualByComparingTo("19.4");
            assertThat(punto.lecturas()).isEmpty();
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportParameterCalibratedEvent.TYPE);
        }

        @Test
        @DisplayName("un punto sin la lectura del patron ni lecturas del equipo no es un punto registrado (V71)")
        void niPatronNiLecturas() {
            assertThatIllegalArgumentException().isThrownBy(() -> new PointRecord(PUNTO, null, List.of()))
                    .withMessageContaining("lectura del patrón");
            assertThatIllegalArgumentException().isThrownBy(() -> new PointRecord(PUNTO, null, null));
        }

        @Test
        @DisplayName("la lectura del patron se guarda como una lectura: puede ser negativa y tiene ocho cifras enteras")
        void laLecturaDelPatronSeNormaliza() {
            PointRecord punto = new PointRecord(PUNTO, new BigDecimal("-18.5"), List.of());

            assertThat(punto.lecturaPatron()).isEqualTo(new BigDecimal("-18.500000"));
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new PointRecord(PUNTO, new BigDecimal("1000000000"), List.of()))
                    .withMessageContaining("lectura del patrón");
        }

        @Test
        @DisplayName("cambiar solo la lectura del patron es un cambio, y quitarla tambien (V71)")
        void laLecturaDelPatronCuenta() {
            ServiceReport reporte = unReporte();
            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"),
                    List.of(new PointRecord(PUNTO, new BigDecimal("19.4"), unPunto(PUNTO, "20.4").lecturas())));
            reporte.pullEvents();

            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"),
                    List.of(new PointRecord(PUNTO, new BigDecimal("19.5"), unPunto(PUNTO, "20.4").lecturas())));
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportParameterCalibratedEvent.TYPE);

            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"), List.of(unPunto(PUNTO, "20.4")));
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportParameterCalibratedEvent.TYPE);
            assertThat(reporte.getCalibracion().parametro(PARAMETRO).orElseThrow().punto(PUNTO).orElseThrow()
                    .lecturaPatron()).isNull();
        }

        @Test
        @DisplayName("la misma lectura del patron con otra escala no es un cambio")
        void laLecturaDelPatronConOtraEscala() {
            ServiceReport reporte = unReporte();
            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"),
                    List.of(new PointRecord(PUNTO, new BigDecimal("19.4"), List.of())));
            reporte.pullEvents();

            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"),
                    List.of(new PointRecord(PUNTO, new BigDecimal("19.40"), List.of())));

            assertThat(reporte.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("no se registran en un reporte retirado")
        void retirado() {
            ServiceReport reporte = unReporte();
            reporte.deactivate();

            assertThatIllegalStateException().isThrownBy(() -> reporte.recordCalibration(
                    PARAMETRO, UNIDAD, new BigDecimal("0.1"), List.of(unPunto(PUNTO, "1"))))
                    .withMessageContaining("retirado");
        }
    }

    @Nested
    @DisplayName("Los patrones de un parametro, copiados")
    class Patrones {

        @Test
        @DisplayName("una copia sin unidad no existe: el mensaje dice que hay que decir cuál es")
        void sinUnidad() {
            assertThatIllegalArgumentException().isThrownBy(() -> unPatronEn(null, UUID.randomUUID(), "0.1"))
                    .withMessageEndingWith("hay que decir cuál es");
        }

        @Test
        @DisplayName("elegir uno guarda su copia con la incertidumbre y el factor k, y emite StandardChosen")
        void elige() {
            ServiceReport reporte = unReporte();

            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));

            CalibrationStandardCopy copia =
                    reporte.getCalibracion().parametro(PARAMETRO).orElseThrow().patron(PATRON).orElseThrow();
            assertThat(copia.incertidumbre()).isEqualByComparingTo("0.3");
            assertThat(copia.factorCobertura()).isEqualByComparingTo("2");
            assertThat(copia.desdeOrden()).isFalse();
            assertThat(copia.uTipica()).isEqualByComparingTo("0.15");
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportStandardChosenEvent.TYPE);
        }

        @Test
        @DisplayName("elegirlo otra vez igual no emite evento, aunque la copia sea de otro dia")
        void igualNoEmite() {
            ServiceReport reporte = unReporte();
            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));
            reporte.pullEvents();

            CalibrationStandardCopy deOtroDia = unPatron(PATRON, "0.3");
            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, new CalibrationStandardCopy(deOtroDia.id(), UNIDAD, false,
                    LocalDate.of(2026, 12, 9), deOtroDia.nombre(), deOtroDia.marca(), deOtroDia.serie(),
                    deOtroDia.certificado(), deOtroDia.vencimiento(), deOtroDia.modelo(), deOtroDia.codigoInterno(),
                    deOtroDia.rango(), deOtroDia.resolucion(), deOtroDia.fechaCalibracion(),
                    deOtroDia.empresaCalibradora(), deOtroDia.incertidumbre(), deOtroDia.factorCobertura()));

            assertThat(reporte.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("elegirlo otra vez refresca la copia: la incertidumbre del certificado renovado reemplaza a la vieja")
        void refresca() {
            ServiceReport reporte = unReporte();
            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));
            reporte.pullEvents();

            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.5"));

            ParameterRecord parametro = reporte.getCalibracion().parametro(PARAMETRO).orElseThrow();
            assertThat(parametro.patrones()).hasSize(1);
            assertThat(parametro.patron(PATRON).orElseThrow().incertidumbre()).isEqualByComparingTo("0.5");
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportStandardChosenEvent.TYPE);
        }

        @Test
        @DisplayName("el ingeniero reclama uno de la orden: deja de ser de la orden")
        void reclama() {
            ServiceReport reporte = unReporte();
            reporte.receiveCalibrationStandardFromWorkOrder(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));
            assertThat(reporte.getCalibracion().parametro(PARAMETRO).orElseThrow().patron(PATRON).orElseThrow()
                    .desdeOrden()).isTrue();

            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));

            assertThat(reporte.getCalibracion().parametro(PARAMETRO).orElseThrow().patron(PATRON).orElseThrow()
                    .desdeOrden()).isFalse();
        }

        @Test
        @DisplayName("la orden no cambia de dueño ni refresca uno que el parametro ya tiene")
        void ordenNoPisa() {
            ServiceReport reporte = unReporte();
            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));
            reporte.pullEvents();

            reporte.receiveCalibrationStandardFromWorkOrder(PARAMETRO, UNIDAD, unPatron(PATRON, "0.9"));

            assertThat(reporte.pullEvents()).isEmpty();
            CalibrationStandardCopy copia =
                    reporte.getCalibracion().parametro(PARAMETRO).orElseThrow().patron(PATRON).orElseThrow();
            assertThat(copia.desdeOrden()).isFalse();
            assertThat(copia.incertidumbre()).isEqualByComparingTo("0.3");
        }

        @Test
        @DisplayName("devolver a la orden quita solo lo que llego por la orden")
        void devolver() {
            ServiceReport reporte = unReporte();
            UUID aMano = UUID.randomUUID();
            reporte.receiveCalibrationStandardFromWorkOrder(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));
            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(aMano, "0.3"));
            reporte.pullEvents();

            reporte.withdrawCalibrationStandardFromWorkOrder(PARAMETRO, aMano);
            assertThat(reporte.pullEvents()).isEmpty();

            reporte.withdrawCalibrationStandardFromWorkOrder(PARAMETRO, PATRON);
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportStandardRemovedEvent.TYPE);
            assertThat(reporte.getCalibracion().parametro(PARAMETRO).orElseThrow().patrones())
                    .extracting(CalibrationStandardCopy::id).containsExactly(aMano);
        }

        @Test
        @DisplayName("quitar un patron deja las lecturas de los puntos como estaban")
        void quitarDejaLasLecturas() {
            ServiceReport reporte = unReporte();
            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));
            reporte.recordCalibration(PARAMETRO, UNIDAD, new BigDecimal("0.1"), List.of(unPunto(PUNTO, "1")));
            reporte.pullEvents();

            reporte.removeCalibrationStandard(PARAMETRO, PATRON);

            ParameterRecord parametro = reporte.getCalibracion().parametro(PARAMETRO).orElseThrow();
            assertThat(parametro.patrones()).isEmpty();
            assertThat(parametro.punto(PUNTO)).isPresent();
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportStandardRemovedEvent.TYPE);
        }

        @Test
        @DisplayName("quitar uno que no esta, o de un parametro que no existe, no hace nada")
        void quitarAusente() {
            ServiceReport reporte = unReporte();
            reporte.removeCalibrationStandard(PARAMETRO, PATRON);
            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));
            reporte.pullEvents();

            reporte.removeCalibrationStandard(PARAMETRO, UUID.randomUUID());
            reporte.removeCalibrationStandard(OTRO_PARAMETRO, PATRON);

            assertThat(reporte.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("un parametro que se queda sin nada deja de guardarse")
        void parametroVacioSeDescarta() {
            ServiceReport reporte = unReporte();
            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));

            reporte.removeCalibrationStandard(PARAMETRO, PATRON);

            assertThat(reporte.getCalibracion().parametros()).isEmpty();
            assertThat(reporte.esDeCalibracion()).isTrue();
        }

        @Test
        @DisplayName("la incertidumbre no puede faltar ni ser negativa y el factor k es al menos 1")
        void copiaInvalida() {
            assertThatIllegalArgumentException().isThrownBy(() -> unPatron(PATRON, "-0.1"));
            assertThatIllegalArgumentException().isThrownBy(() -> new CalibrationStandardCopy(PATRON, UNIDAD, false, null,
                    "P", null, "S", "C", LocalDate.of(2027, 1, 1), null, null, null, null, null, null,
                    new BigDecimal("0.1"), new BigDecimal("0.9")));
            assertThatIllegalArgumentException().isThrownBy(() -> new CalibrationStandardCopy(PATRON, UNIDAD, false, null,
                    "P", null, "S", "C", LocalDate.of(2027, 1, 1), null, null, null, null, null, null,
                    null, new BigDecimal("2")));
        }

        @Test
        @DisplayName("la vigencia cuenta el ultimo dia")
        void vigencia() {
            CalibrationStandardCopy copia = unPatron(PATRON, "0.3");

            assertThat(copia.vigenteEl(LocalDate.of(2027, 6, 1))).isTrue();
            assertThat(copia.vigenteEl(LocalDate.of(2027, 6, 2))).isFalse();
        }

        @Test
        @DisplayName("en un reporte cerrado no se elige, ni se recibe de la orden, ni se quita un patron")
        void noEnUnCerrado() {
            ServiceReport reporte = unReporte();
            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null), new IntakeCheck(IntakeState.CONFORME, null),
                    List.of());
            reporte.fill(null, null, "Hecho", null, ServiceResult.OPERATIVO);
            reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.of(2026, 12, 16, 10, 0));
            UUID otro = UUID.randomUUID();

            assertThatIllegalStateException()
                    .isThrownBy(() -> reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(otro, "0.3")))
                    .withMessageContaining("cerrado");
            assertThatIllegalStateException().isThrownBy(() -> reporte.receiveCalibrationStandardFromWorkOrder(
                    PARAMETRO, UNIDAD, unPatron(otro, "0.3"))).withMessageContaining("cerrado");
            assertThatIllegalStateException().isThrownBy(() -> reporte.removeCalibrationStandard(PARAMETRO, PATRON))
                    .withMessageContaining("cerrado");
            assertThatIllegalStateException()
                    .isThrownBy(() -> reporte.withdrawCalibrationStandardFromWorkOrder(PARAMETRO, PATRON))
                    .withMessageContaining("cerrado");
            assertThat(reporte.getCalibracion().parametro(PARAMETRO).orElseThrow().patrones())
                    .extracting(CalibrationStandardCopy::id).containsExactly(PATRON);
        }

        @Test
        @DisplayName("el agregado no se cierra con un patron de calibracion vencido el dia del cierre, aunque nadie mas lo mire")
        void noCierraConUnPatronVencido() {
            ServiceReport reporte = unReporte();
            reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3"));
            reporte.recordIntake(new IntakeCheck(IntakeState.CONFORME, null), new IntakeCheck(IntakeState.CONFORME, null),
                    List.of());
            reporte.fill(null, null, "Hecho", null, ServiceResult.OPERATIVO);

            // Vence el 2027-06-01: el 2 ya no certifica nada.
            assertThatIllegalStateException()
                    .isThrownBy(() -> reporte.finish(UnDocumento.CUALQUIERA, LocalDateTime.of(2027, 6, 2, 9, 0)))
                    .withMessageContaining("venció");
            assertThat(reporte.getEstado()).isEqualTo(
                    com.malphasos.malphasos.report.domain.serviceReport.ReportState.BORRADOR);
        }

        @Test
        @DisplayName("un parametro no lleva dos veces el mismo patron, ni lecturas sin la resolucion")
        void registroInvalido() {
            assertThatIllegalArgumentException().isThrownBy(() -> new ParameterRecord(PARAMETRO, UNIDAD,
                    new BigDecimal("0.1"), List.of(unPatron(PATRON, "0.3"), unPatron(PATRON, "0.4")), List.of()))
                    .withMessageContaining("dos veces");
            assertThatIllegalArgumentException().isThrownBy(() -> new ParameterRecord(PARAMETRO, UNIDAD, null,
                    List.of(), List.of(unPunto(PUNTO, "1")))).withMessageContaining("resolución");
        }

        @Test
        @DisplayName("un parametro vacio no entra a un registro que no lo tenia")
        void vacioNoEntra() {
            CalibrationRecord registro = CalibrationRecord.empty();

            CalibrationRecord con = registro.con(new ParameterRecord(PARAMETRO, UNIDAD, null, List.of(), List.of()));

            assertThat(con.parametros()).isEmpty();
        }

        @Test
        @DisplayName("no se eligen patrones en un reporte que ya tiene lecturas de verificacion")
        void noMezclaConVerificacion() {
            ServiceReport reporte = unReporte();
            reporte.recordVerification(List.of(VerificationReading.of(
                    UUID.randomUUID(), UUID.randomUUID(), 1, BigDecimal.ONE, BigDecimal.ONE)));

            assertThatIllegalStateException()
                    .isThrownBy(() -> reporte.useCalibrationStandard(PARAMETRO, UNIDAD, unPatron(PATRON, "0.3")));
        }
    }

    @Nested
    @DisplayName("Cuando la plantilla cambia la unidad de un parametro")
    class CambioDeUnidad {

        private final UUID kpa = UUID.randomUUID();
        private final UUID mmhg = UUID.randomUUID();

        @Test
        @DisplayName("reenviar las lecturas en la unidad nueva suelta los patrones copiados en la vieja: hay que elegirlos otra vez")
        void reenviarSueltaLosPatrones() {
            ServiceReport reporte = unReporte();
            reporte.useCalibrationStandard(PARAMETRO, kpa, unPatronEn(kpa, PATRON, "0.3"));
            reporte.recordCalibration(PARAMETRO, kpa, new BigDecimal("0.1"), List.of(unPunto(PUNTO, "100.0")));
            reporte.pullEvents();

            reporte.recordCalibration(PARAMETRO, mmhg, new BigDecimal("0.1"), List.of(unPunto(PUNTO, "750.0")));

            ParameterRecord parametro = reporte.getCalibracion().parametro(PARAMETRO).orElseThrow();
            assertThat(parametro.idUnidad()).isEqualTo(mmhg);
            assertThat(parametro.patrones()).isEmpty();
            assertThat(tiposDe(reporte)).containsExactly(ServiceReportParameterCalibratedEvent.TYPE);
        }

        @Test
        @DisplayName("con la misma unidad los patrones se quedan")
        void conLaMismaUnidadSeQuedan() {
            ServiceReport reporte = unReporte();
            reporte.useCalibrationStandard(PARAMETRO, kpa, unPatronEn(kpa, PATRON, "0.3"));

            reporte.recordCalibration(PARAMETRO, kpa, new BigDecimal("0.1"), List.of(unPunto(PUNTO, "100.0")));

            assertThat(reporte.getCalibracion().parametro(PARAMETRO).orElseThrow().patrones()).hasSize(1);
        }

        @Test
        @DisplayName("elegir un patron en la unidad nueva suelta los de la vieja y no deja a las lecturas viejas pasar por nuevas")
        void elegirSueltaLosViejos() {
            ServiceReport reporte = unReporte();
            reporte.useCalibrationStandard(PARAMETRO, kpa, unPatronEn(kpa, PATRON, "0.3"));
            reporte.recordCalibration(PARAMETRO, kpa, new BigDecimal("0.1"), List.of(unPunto(PUNTO, "100.0")));
            UUID otroPatron = UUID.randomUUID();

            reporte.useCalibrationStandard(PARAMETRO, mmhg, unPatronEn(mmhg, otroPatron, "2.0"));

            ParameterRecord parametro = reporte.getCalibracion().parametro(PARAMETRO).orElseThrow();
            assertThat(parametro.patrones()).extracting(CalibrationStandardCopy::id).containsExactly(otroPatron);
            // Las lecturas son de antes del cambio: el registro sigue diciendo la unidad en que se tomaron, y asi se
            // sabe que estan obsoletas en vez de leerse en mmHg.
            assertThat(parametro.idUnidad()).isEqualTo(kpa);
            assertThat(parametro.puntos()).hasSize(1);
        }

        @Test
        @DisplayName("sin nada medido, elegir un patron en la unidad nueva adopta la unidad nueva")
        void sinNadaMedidoAdoptaLaNueva() {
            ServiceReport reporte = unReporte();
            reporte.useCalibrationStandard(PARAMETRO, kpa, unPatronEn(kpa, PATRON, "0.3"));

            reporte.useCalibrationStandard(PARAMETRO, mmhg, unPatronEn(mmhg, UUID.randomUUID(), "2.0"));

            ParameterRecord parametro = reporte.getCalibracion().parametro(PARAMETRO).orElseThrow();
            assertThat(parametro.idUnidad()).isEqualTo(mmhg);
            assertThat(parametro.patrones()).hasSize(1);
        }

        @Test
        @DisplayName("el patron de la orden en la unidad nueva se recibe aunque el mismo patron ya estuviera copiado en la vieja")
        void laOrdenRefrescaElPatronDeOtraUnidad() {
            ServiceReport reporte = unReporte();
            reporte.useCalibrationStandard(PARAMETRO, kpa, unPatronEn(kpa, PATRON, "0.3"));
            reporte.pullEvents();

            reporte.receiveCalibrationStandardFromWorkOrder(PARAMETRO, mmhg, unPatronEn(mmhg, PATRON, "2.0"));

            CalibrationStandardCopy copia = reporte.getCalibracion().parametro(PARAMETRO).orElseThrow()
                    .patron(PATRON).orElseThrow();
            assertThat(copia.idUnidad()).isEqualTo(mmhg);
            assertThat(copia.desdeOrden()).isTrue();
        }

        @Test
        @DisplayName("un patron necesita decir la unidad de su incertidumbre")
        void sinUnidad() {
            assertThatIllegalArgumentException().isThrownBy(() -> unPatronEn(null, PATRON, "0.3"));
        }
    }
}

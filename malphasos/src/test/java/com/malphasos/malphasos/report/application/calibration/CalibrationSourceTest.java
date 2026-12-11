package com.malphasos.malphasos.report.application.calibration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSource;
import com.malphasos.malphasos.report.domain.exception.CalibrationNotApplicableException;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluator;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationResults;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * De dónde sale lo que dice una calibración (2026-12-11): un cerrado, de lo que congeló su cierre; un borrador, de la
 * plantilla de hoy y contra hoy. Y qué congela el cierre.
 */
class CalibrationSourceTest {

    private static final LocalDate CIERRE = LocalDate.of(2026, 6, 1);
    private static final LocalDate HOY = LocalDate.of(2026, 12, 11);

    private final CalibrationTemplate plantilla = UnaPlantilla.completa();
    private final CalibrationSnapshot congelada = UnaFotografia.de(plantilla);
    private final UUID parametro = plantilla.getParametros().getFirst().id();

    private static BigDecimal d(String valor) {
        return new BigDecimal(valor);
    }

    /** Lo medido: la exactitud del primer punto, con un patrón cuyo certificado vence entre el cierre y hoy. */
    private CalibrationRecord medido() {
        CalibrationStandardCopy patron = new CalibrationStandardCopy(UUID.randomUUID(), UnaPlantilla.UNIDAD, false,
                CIERRE, "Patron", null, "S-1", "CAL-1", LocalDate.of(2026, 6, 15), null, null, null, null, null, null,
                d("0.3"), d("2"));

        return new CalibrationRecord(new AmbientConditions(d("20"), d("20.5"), d("55"), d("56"), null), List.of(
                new ParameterRecord(parametro, UnaPlantilla.UNIDAD, d("0.1"), List.of(patron), List.of(new PointRecord(
                        UnaPlantilla.punto(plantilla, 0, CalibrationShape.EXACTITUD, 0).id(), null,
                        List.of(new PointReading(1, d("20.1"))))))));
    }

    private static ReportDocument documento(CalibrationSnapshot calibracion, CalibrationResults resultados) {
        ReportDocument base = UnDocumento.CUALQUIERA;

        return new ReportDocument(base.version(), base.orden(), base.cliente(), base.equipo(), base.verificaciones(),
                base.empresa(), base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(), base.patrones(), calibracion,
                resultados);
    }

    private static ServiceReport cerrado(ReportDocument documento, CalibrationRecord registro) {
        return ServiceReport.rehydrate(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), ReportState.FINALIZADO,
                null, null, "Calibrado", null, null, null, List.of(), null, null, List.of(), null,
                ServiceResult.FUERA_DE_SERVICIO, CIERRE.atTime(9, 0), List.of(), List.of(), true, documento, false, null,
                null, registro);
    }

    /** Ni la plantilla de hoy ni la sugerencia se piden de un cerrado. */
    private static CalibrationSnapshot nadaDeHoy() {
        throw new AssertionError("Un reporte cerrado no consulta la plantilla de hoy");
    }

    private static Map<UUID, BigDecimal> nadaQueSugerir(CalibrationSnapshot plantilla) {
        throw new AssertionError("Un reporte cerrado no sugiere resoluciones");
    }

    @Nested
    @DisplayName("Un reporte cerrado")
    class Cerrado {

        @Test
        @DisplayName("con resultados congelados (version 4) responde con ellos, sin la plantilla de hoy ni el dia de hoy")
        void conResultados() {
            CalibrationRecord registro = medido();
            // Congelados el dia del cierre, cuando el certificado valia.
            CalibrationEvaluation delCierre = CalibrationEvaluator.evaluate(congelada, registro, Map.of(), CIERRE,
                    ServiceResult.FUERA_DE_SERVICIO);
            ServiceReport reporte = cerrado(documento(congelada, CalibrationResults.of(delCierre)), registro);

            CalibrationSource.Outcome resultado = CalibrationSource.of(reporte,
                    CalibrationSourceTest::nadaDeHoy, CalibrationSourceTest::nadaQueSugerir, HOY);

            assertThat(resultado.congelado()).isTrue();
            assertThat(resultado.plantilla()).isEqualTo(congelada);
            assertThat(resultado.evaluacion().parametros().getFirst().patrones().getFirst().vigente()).isTrue();
            assertThat(resultado.evaluacion().parametros().getFirst().pruebas().getFirst().puntos().getFirst().impreso()
                    .uExpandida()).hasToString("0.31");
        }

        @Test
        @DisplayName("lee lo congelado aunque diga otra cosa que el calculo de hoy: el informe firmado no se recalcula")
        void loCongeladoManda() {
            CalibrationRecord registro = medido();
            // Lo que congelo el cierre dice que el certificado no valia; recalcular contra el dia del cierre diria que si.
            CalibrationEvaluation otroDia = CalibrationEvaluator.evaluate(congelada, registro, Map.of(),
                    LocalDate.of(2026, 7, 1), ServiceResult.FUERA_DE_SERVICIO);
            ServiceReport reporte = cerrado(documento(congelada, CalibrationResults.of(otroDia)), registro);

            CalibrationSource.Outcome resultado = CalibrationSource.of(reporte,
                    CalibrationSourceTest::nadaDeHoy, CalibrationSourceTest::nadaQueSugerir, HOY);

            assertThat(resultado.evaluacion().parametros().getFirst().patrones().getFirst().vigente()).isFalse();
        }

        @Test
        @DisplayName("retirado al sustituirlo sigue diciendo lo que congelo su cierre: retirar no toca el documento")
        void retirado() {
            CalibrationRecord registro = medido();
            CalibrationEvaluation delCierre = CalibrationEvaluator.evaluate(congelada, registro, Map.of(), CIERRE,
                    ServiceResult.FUERA_DE_SERVICIO);
            ReportDocument documento = documento(congelada, CalibrationResults.of(delCierre));
            ServiceReport reporte = cerrado(documento, registro);

            reporte.deactivate();

            assertThat(reporte.getDocumento()).isSameAs(documento);
            CalibrationSource.Outcome resultado = CalibrationSource.of(reporte,
                    CalibrationSourceTest::nadaDeHoy, CalibrationSourceTest::nadaQueSugerir, HOY);
            assertThat(resultado.congelado()).isTrue();
            assertThat(resultado.evaluacion()).usingRecursiveComparison()
                    .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                    .isEqualTo(delCierre);
        }

        @Test
        @DisplayName("sin resultados, un documento de la version 3, se recalcula contra su plantilla y el dia del cierre")
        void versionTres() {
            CalibrationRecord registro = medido();
            ServiceReport reporte = cerrado(documento(congelada, null), registro);

            CalibrationSource.Outcome resultado = CalibrationSource.of(reporte,
                    CalibrationSourceTest::nadaDeHoy, CalibrationSourceTest::nadaQueSugerir, HOY);

            assertThat(resultado.congelado()).isTrue();
            assertThat(resultado.evaluacion()).isEqualTo(CalibrationEvaluator.evaluate(congelada, registro, Map.of(),
                    CIERRE, ServiceResult.FUERA_DE_SERVICIO));
            // Contra hoy el certificado ya vencio; el dia del cierre no.
            assertThat(resultado.evaluacion().parametros().getFirst().patrones().getFirst().vigente()).isTrue();
        }

        @Test
        @DisplayName("sin plantilla congelada no es una calibracion: 409, sin mirar la de hoy")
        void sinPlantilla() {
            ServiceReport reporte = cerrado(UnDocumento.CUALQUIERA, medido());

            assertThatThrownBy(() -> CalibrationSource.of(reporte, CalibrationSourceTest::nadaDeHoy,
                    CalibrationSourceTest::nadaQueSugerir, HOY))
                    .isInstanceOf(CalibrationNotApplicableException.class);
        }
    }

    @Nested
    @DisplayName("Un borrador")
    class Borrador {

        @Test
        @DisplayName("se calcula con la plantilla de hoy, contra hoy y con la sugerencia de esa plantilla")
        void enVivo() {
            ServiceReport reporte = ServiceReport.open(UUID.randomUUID(), UUID.randomUUID());
            CalibrationRecord registro = medido();
            registro.parametros().forEach(p -> {
                reporte.recordCalibration(p.idParametro(), p.idUnidad(), p.resolucion(), p.puntos());
                p.patrones().forEach(copia -> reporte.useCalibrationStandard(p.idParametro(), p.idUnidad(), copia));
            });

            CalibrationSource.Outcome resultado = CalibrationSource.of(reporte, () -> congelada,
                    foto -> Map.of(foto.parametros().getFirst().id(), d("0.5")), HOY);

            assertThat(resultado.congelado()).isFalse();
            // Hoy el certificado ya vencio.
            assertThat(resultado.evaluacion().parametros().getFirst().patrones().getFirst().vigente()).isFalse();
            assertThat(resultado.evaluacion().parametros().getFirst().resolucionAnterior()).isEqualByComparingTo("0.5");
        }
    }

    @Nested
    @DisplayName("Lo que congela el cierre")
    class Congelar {

        @Test
        @DisplayName("una calibracion: lo calculado contra su plantilla congelada, el dia del cierre y su resultado")
        void unaCalibracion() {
            ServiceReport reporte = cerrado(documento(congelada, null), medido());

            CalibrationEvaluation calculada =
                    CalibrationSource.atClose(documento(congelada, null), reporte, CIERRE).orElseThrow();
            ReportDocument congelado = CalibrationSource.freeze(documento(congelada, null), calculada);

            assertThat(congelado.resultadosCalibracion()).isEqualTo(CalibrationResults.of(CalibrationEvaluator.evaluate(
                    congelada, reporte.getCalibracion(), Map.of(), CIERRE, ServiceResult.FUERA_DE_SERVICIO)));
            assertThat(congelado.resultadosCalibracion().parametros().getFirst().patrones().getFirst().vigente())
                    .isTrue();
            // Fuera de servicio no falta nada aunque falten lecturas: el resultado del reporte entra en lo que falta.
            assertThat(congelado.resultadosCalibracion().faltantes()).isEmpty();
            assertThat(congelado.calibracion()).isEqualTo(congelada);
        }

        @Test
        @DisplayName("un reporte que no calibra: nada que calcular ni que congelar")
        void sinCalibracion() {
            ServiceReport reporte = cerrado(UnDocumento.CUALQUIERA, null);

            assertThat(CalibrationSource.atClose(UnDocumento.CUALQUIERA, reporte, CIERRE)).isEmpty();
            assertThat(UnDocumento.congeladoAlCerrar(UnDocumento.CUALQUIERA, reporte, CIERRE))
                    .isSameAs(UnDocumento.CUALQUIERA);
        }
    }
}

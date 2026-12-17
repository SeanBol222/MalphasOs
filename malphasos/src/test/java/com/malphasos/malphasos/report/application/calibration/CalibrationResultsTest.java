package com.malphasos.malphasos.report.application.calibration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Lo que una calibración congela al cerrar (versión 4, 2026-12-11): solo lo calculado, y vuelto a juntar con la
 * plantilla y lo medido dice exactamente lo mismo que el cálculo de ese día.
 */
class CalibrationResultsTest {

    private static final LocalDate CIERRE = LocalDate.of(2026, 12, 11);
    private static final AmbientConditions CONDICIONES = new AmbientConditions(
            new BigDecimal("20"), new BigDecimal("20.5"), new BigDecimal("55"), new BigDecimal("56"), null);

    private final CalibrationTemplate plantilla = UnaPlantilla.completa();
    private final CalibrationSnapshot snapshot = UnaFotografia.de(plantilla);
    private final UUID parametro = plantilla.getParametros().getFirst().id();

    private static BigDecimal d(String valor) {
        return new BigDecimal(valor);
    }

    private static CalibrationStandardCopy patron(UUID id, String incertidumbre, LocalDate vencimiento, UUID unidad) {
        return new CalibrationStandardCopy(id, unidad, false, CIERRE, "Patron", null, "S-1", "CAL-1", vencimiento,
                null, null, null, null, null, null, d(incertidumbre), d("2"));
    }

    private static CalibrationStandardCopy patron(UUID id, String incertidumbre) {
        return patron(id, incertidumbre, LocalDate.of(2027, 1, 1), UnaPlantilla.UNIDAD);
    }

    private PointRecord lecturasDe(CalibrationTemplate de, CalibrationShape forma, int posicion, String... valores) {
        List<PointReading> lecturas = new ArrayList<>();
        for (int i = 0; i < valores.length; i++) {
            lecturas.add(new PointReading(i + 1, d(valores[i])));
        }

        return new PointRecord(UnaPlantilla.punto(de, 0, forma, posicion).id(), null, lecturas);
    }

    /** La calibración completa de la plantilla de prueba: un patrón de U = 0,3 con k = 2 y resolución 0,1. */
    private CalibrationRecord completa(CalibrationStandardCopy... patrones) {
        return new CalibrationRecord(CONDICIONES, List.of(new ParameterRecord(parametro, UnaPlantilla.UNIDAD, d("0.1"),
                List.of(patrones), List.of(
                        lecturasDe(plantilla, CalibrationShape.EXACTITUD, 0, "20.1"),
                        lecturasDe(plantilla, CalibrationShape.EXACTITUD, 1, "37.2"),
                        lecturasDe(plantilla, CalibrationShape.POSICIONES, 0, "100.1"),
                        lecturasDe(plantilla, CalibrationShape.POSICIONES, 1, "100.0"),
                        lecturasDe(plantilla, CalibrationShape.REPETIBILIDAD, 0, "37.0", "37.1", "37.2")))));
    }

    private CalibrationEvaluation calculada(CalibrationSnapshot foto, CalibrationRecord registro, ServiceResult resultado) {
        return CalibrationEvaluator.evaluate(foto, registro, Map.of(), CIERRE, resultado);
    }

    /** Congelar y volver a leer: lo que hace el cierre y lo que hace después la vista de un cerrado. */
    private static CalibrationEvaluation congeladaYLeida(
            CalibrationEvaluation evaluacion, CalibrationSnapshot foto, CalibrationRecord registro) {
        return CalibrationResults.of(evaluacion).evaluation(foto, registro);
    }

    /**
     * Que la lectura de lo congelado diga lo mismo que el cálculo: los mismos valores —un cero con escala negativa,
     * {@code 0E+13}, se congela como {@code 0}, que es el mismo número— y, en lo impreso, el mismo texto exacto.
     */
    private static void diceLoMismo(CalibrationEvaluation leida, CalibrationEvaluation calculada) {
        assertThat(leida).usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(calculada);
        assertThat(impresos(leida)).isEqualTo(impresos(calculada)).doesNotContainNull();
    }

    /** Lo impreso de cada punto calculado, como el texto que se firma. */
    private static List<String> impresos(CalibrationEvaluation evaluacion) {
        return evaluacion.parametros().stream()
                .flatMap(p -> p.pruebas().stream())
                .flatMap(t -> t.puntos().stream())
                .filter(p -> p.impreso() != null)
                .map(p -> String.join("|", p.impreso().media().toPlainString(), p.impreso().error().toPlainString(),
                        p.impreso().desviacion() == null ? "-" : p.impreso().desviacion().toPlainString(),
                        p.impreso().uExpandida().toPlainString(), String.valueOf(p.impreso().conforme()),
                        String.valueOf(p.impreso().marcado())))
                .toList();
    }

    private CalibrationResults.Punto punto(CalibrationResults resultados, CalibrationShape forma, int posicion) {
        UUID id = UnaPlantilla.punto(plantilla, 0, forma, posicion).id();

        return resultados.parametros().getFirst().pruebas().stream()
                .flatMap(prueba -> prueba.puntos().stream())
                .filter(p -> p.id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    @Nested
    @DisplayName("Congelar y volver a leer dice lo mismo que el calculo del dia del cierre")
    class IdaYVuelta {

        @Test
        @DisplayName("una calibracion completa, con las tres formas de prueba")
        void unaCompleta() {
            CalibrationRecord registro = completa(patron(UUID.randomUUID(), "0.3"));
            CalibrationEvaluation evaluacion = calculada(snapshot, registro, ServiceResult.OPERATIVO);

            diceLoMismo(congeladaYLeida(evaluacion, snapshot, registro), evaluacion);
            assertThat(evaluacion.completo()).isTrue();
        }

        @Test
        @DisplayName("con la resolucion del cero contada dos veces, como una bascula")
        void resolucionEnCero() {
            CalibrationTemplate bascula = UnaPlantilla.conResolucionEnCero();
            CalibrationSnapshot foto = UnaFotografia.de(bascula);
            CalibrationRecord registro = new CalibrationRecord(CONDICIONES, List.of(new ParameterRecord(
                    bascula.getParametros().getFirst().id(), UnaPlantilla.UNIDAD, d("0.1"),
                    List.of(patron(UUID.randomUUID(), "0.3")), List.of(
                            lecturasDe(bascula, CalibrationShape.EXACTITUD, 0, "20.1"),
                            lecturasDe(bascula, CalibrationShape.REPETIBILIDAD, 0, "37.0", "37.0", "37.0")))));
            CalibrationEvaluation evaluacion = calculada(foto, registro, ServiceResult.OPERATIVO);

            diceLoMismo(congeladaYLeida(evaluacion, foto, registro), evaluacion);
        }

        @Test
        @DisplayName("con puntos libres: la referencia es la lectura del patron (V71)")
        void puntosLibres() {
            CalibrationTemplate termohigrometro = UnaPlantilla.conPuntosLibres();
            CalibrationSnapshot foto = UnaFotografia.de(termohigrometro);
            CalibrationRecord registro = new CalibrationRecord(CONDICIONES, List.of(new ParameterRecord(
                    termohigrometro.getParametros().getFirst().id(), UnaPlantilla.UNIDAD, d("0.1"),
                    List.of(patron(UUID.randomUUID(), "0.3")), List.of(
                            new PointRecord(UnaPlantilla.punto(termohigrometro, 0, CalibrationShape.EXACTITUD, 0).id(),
                                    d("-4.2"), List.of(new PointReading(1, d("-4.6")))),
                            lecturasDe(termohigrometro, CalibrationShape.EXACTITUD, 1, "37.1"),
                            new PointRecord(UnaPlantilla.punto(termohigrometro, 0, CalibrationShape.REPETIBILIDAD, 0)
                                    .id(), d("19.4"), List.of(new PointReading(1, d("20.4")),
                                    new PointReading(2, d("20.4")), new PointReading(3, d("20.4"))))))));
            CalibrationEvaluation evaluacion = calculada(foto, registro, ServiceResult.OPERATIVO);

            CalibrationEvaluation leida = congeladaYLeida(evaluacion, foto, registro);

            diceLoMismo(leida, evaluacion);
            assertThat(leida.parametros().getFirst().pruebas().getFirst().puntos().getFirst().referencia())
                    .isEqualByComparingTo("-4.2");
        }

        @Test
        @DisplayName("fuera de servicio, sin una sola lectura: sin resultados y sin nada que falte")
        void fueraDeServicio() {
            CalibrationRecord registro = new CalibrationRecord(CONDICIONES, List.of(new ParameterRecord(parametro,
                    UnaPlantilla.UNIDAD, null, List.of(patron(UUID.randomUUID(), "0.3")), List.of())));
            CalibrationEvaluation evaluacion = calculada(snapshot, registro, ServiceResult.FUERA_DE_SERVICIO);

            diceLoMismo(congeladaYLeida(evaluacion, snapshot, registro), evaluacion);
            assertThat(evaluacion.faltantes()).isEmpty();
        }

        @Test
        @DisplayName("lo que falta, un patron vencido, uno en otra unidad, un parametro obsoleto y uno huerfano")
        void conTodoLoQueSePuedeDecir() {
            UUID huerfano = UUID.randomUUID();
            CalibrationRecord registro = new CalibrationRecord(AmbientConditions.empty(), List.of(
                    // Una lectura mas alla de la unica que declara la exactitud: el parametro es obsoleto.
                    new ParameterRecord(parametro, UnaPlantilla.UNIDAD, d("0.1"), List.of(
                            patron(UUID.randomUUID(), "0.3", LocalDate.of(2026, 1, 1), UnaPlantilla.UNIDAD),
                            patron(UUID.randomUUID(), "0.3", LocalDate.of(2027, 1, 1), UUID.randomUUID())), List.of(
                            new PointRecord(UnaPlantilla.punto(plantilla, 0, CalibrationShape.EXACTITUD, 0).id(), null,
                                    List.of(new PointReading(1, d("20")), new PointReading(2, d("20.1")))))),
                    new ParameterRecord(huerfano, UnaPlantilla.UNIDAD, d("0.1"), List.of(), List.of())));
            CalibrationEvaluation evaluacion = calculada(snapshot, registro, ServiceResult.OPERATIVO);

            assertThat(evaluacion.obsoletos()).isEqualTo(1);
            assertThat(evaluacion.huerfanos()).isEqualTo(1);
            assertThat(evaluacion.parametros().getFirst().patrones()).anyMatch(p -> !p.vigente())
                    .anyMatch(p -> p.otraUnidad());
            assertThat(evaluacion.faltantes()).isNotEmpty();
            diceLoMismo(congeladaYLeida(evaluacion, snapshot, registro), evaluacion);
        }

        @Test
        @DisplayName("un punto fuera del EMP, con el resultado operativo: lo no conforme y lo que falta se congelan")
        void noConforme() {
            CalibrationRecord registro = new CalibrationRecord(CONDICIONES, List.of(new ParameterRecord(parametro,
                    UnaPlantilla.UNIDAD, d("0.1"), List.of(patron(UUID.randomUUID(), "0.3")), List.of(
                            lecturasDe(plantilla, CalibrationShape.EXACTITUD, 0, "21.0")))));
            CalibrationEvaluation evaluacion = calculada(snapshot, registro, ServiceResult.OPERATIVO);

            assertThat(evaluacion.hayNoConforme()).isTrue();
            diceLoMismo(congeladaYLeida(evaluacion, snapshot, registro), evaluacion);
        }
    }

    @Nested
    @DisplayName("Lo que se congela")
    class LoQueSeCongela {

        @Test
        @DisplayName("lo impreso de cada punto, el texto exacto con sus ceros: el informe firmado")
        void loImpreso() {
            CalibrationResults resultados = CalibrationResults.of(
                    calculada(snapshot, completa(patron(UUID.randomUUID(), "0.3")), ServiceResult.OPERATIVO));

            // u_c de un punto con una lectura: √(0,15² + (0,1/√12)²) = 0,15275…; U = 0,3055… → 0,31 hacia arriba.
            assertThat(punto(resultados, CalibrationShape.EXACTITUD, 0).resultado().impreso())
                    .isEqualTo(new CalibrationResults.Impreso("20.10", "0.10", null, "0.31"));
            assertThat(punto(resultados, CalibrationShape.EXACTITUD, 1).resultado().impreso())
                    .isEqualTo(new CalibrationResults.Impreso("37.20", "0.20", null, "0.31"));
            assertThat(punto(resultados, CalibrationShape.POSICIONES, 0).resultado().impreso())
                    .isEqualTo(new CalibrationResults.Impreso("100.10", "0.10", null, "0.31"));
            assertThat(punto(resultados, CalibrationShape.POSICIONES, 1).resultado().impreso())
                    .isEqualTo(new CalibrationResults.Impreso("100.00", "0.00", null, "0.31"));
            // s = 0,1 y s/√3 entra al presupuesto: U = 0,3266… → 0,33; la s con sus dos cifras, 0,10.
            assertThat(punto(resultados, CalibrationShape.REPETIBILIDAD, 0).resultado().impreso())
                    .isEqualTo(new CalibrationResults.Impreso("37.10", "0.10", "0.10", "0.33"));
        }

        @Test
        @DisplayName("lo sin redondear, la referencia, la conformidad y la marca de cada punto")
        void loSinRedondear() {
            CalibrationResults resultados = CalibrationResults.of(
                    calculada(snapshot, completa(patron(UUID.randomUUID(), "0.3")), ServiceResult.OPERATIVO));

            CalibrationResults.Punto exactitud = punto(resultados, CalibrationShape.EXACTITUD, 1);
            assertThat(exactitud.referencia()).isEqualTo("37.000000");
            assertThat(exactitud.completo()).isTrue();
            assertThat(exactitud.resultado().error()).isEqualTo("0.200000");
            assertThat(exactitud.resultado().uPatron()).isEqualTo("0.15");
            assertThat(exactitud.resultado().uExpandida()).startsWith("0.3055050463303893");
            assertThat(exactitud.resultado().conforme()).isTrue();
            // 0,2 + 0,3055 > 0,5: la aceptacion simple lo deja pasar y la banda de guarda no.
            assertThat(exactitud.resultado().marcado()).isTrue();
            assertThat(punto(resultados, CalibrationShape.POSICIONES, 0).referencia()).isEqualTo("100.000000");
            assertThat(punto(resultados, CalibrationShape.REPETIBILIDAD, 0).resultado().marcado()).isFalse();
        }

        @Test
        @DisplayName("el patron que decide la incertidumbre del parametro: el de mayor U/k")
        void elPatronQueDecide() {
            UUID chico = UUID.fromString("00000000-0000-0000-0000-000000000001");
            UUID grande = UUID.fromString("00000000-0000-0000-0000-000000000002");

            CalibrationResults resultados = CalibrationResults.of(calculada(snapshot,
                    completa(patron(grande, "0.8"), patron(chico, "0.1")), ServiceResult.OPERATIVO));

            assertThat(resultados.parametros().getFirst().idPatron()).isEqualTo(grande);
            assertThat(resultados.parametros().getFirst().patrones()).extracting(CalibrationResults.Patron::uTipica)
                    .containsExactly("0.4", "0.05");
        }

        @Test
        @DisplayName("al leer un cerrado, la U tipica del patron es la congelada, no la que daria hoy su copia")
        void laUTipicaCongelada() {
            CalibrationRecord registro = completa(patron(UUID.randomUUID(), "0.3"));
            CalibrationResults resultados = CalibrationResults.of(
                    calculada(snapshot, registro, ServiceResult.OPERATIVO));
            CalibrationResults.Parametro congelado = resultados.parametros().getFirst();
            CalibrationResults.Patron suyo = congelado.patrones().getFirst();
            // Lo que el cierre escribio: si la cuenta de U / k cambiara algun dia, el informe firmado no cambia.
            CalibrationResults otro = new CalibrationResults(resultados.puntosTotales(), resultados.puntosCompletos(),
                    resultados.obsoletos(), resultados.huerfanos(), resultados.hayNoConforme(), resultados.faltantes(),
                    List.of(new CalibrationResults.Parametro(congelado.id(), congelado.obsoleto(), congelado.idPatron(),
                            List.of(new CalibrationResults.Patron(suyo.id(), "0.2", suyo.vigente(), suyo.otraUnidad())),
                            congelado.pruebas())));

            CalibrationEvaluation leida = otro.evaluation(snapshot, registro);

            assertThat(suyo.uTipica()).isEqualTo("0.15");
            assertThat(leida.parametros().getFirst().patrones().getFirst().uTipica()).isEqualByComparingTo("0.2");
        }

        @Test
        @DisplayName("una plantilla congelada sin regla ni calculo se lee con los de siempre: aceptacion simple y GUM-1")
        void reglaYCalculoPorDefecto() {
            CalibrationSnapshot sinEllos = new CalibrationSnapshot("Metodo", List.of(), null, null);

            assertThat(sinEllos.reglaDecision()).isEqualTo(CalibrationSnapshot.ACEPTACION_SIMPLE);
            assertThat(sinEllos.calculo()).isEqualTo(CalibrationSnapshot.GUM_1);
        }

        @Test
        @DisplayName("los numeros como texto, sin exponente: una U de una millonesima no se escribe 5.8E-7")
        void sinExponente() {
            CalibrationResults resultados = CalibrationResults.of(
                    calculada(snapshot, completa(patron(UUID.randomUUID(), "0.0000003")), ServiceResult.OPERATIVO));
            resultados.parametros().getFirst().pruebas().forEach(prueba -> prueba.puntos().forEach(p ->
                    assertThat(p.resultado().uPatron()).isEqualTo("0.00000015").doesNotContain("E")));
        }
    }

    @Nested
    @DisplayName("Un documento que no es el que escribio el cierre")
    class DocumentoAjeno {

        @Test
        @DisplayName("si la plantilla tiene un punto que los resultados no traen, no se calcula para tapar el hueco")
        void unPuntoQueNoEsta() {
            CalibrationRecord registro = completa(patron(UUID.randomUUID(), "0.3"));
            CalibrationResults resultados = CalibrationResults.of(calculada(snapshot, registro, ServiceResult.OPERATIVO));
            // La plantilla de hoy, con otros identificadores: la congelada ya no es esta.
            CalibrationSnapshot otra = UnaFotografia.de(UnaPlantilla.completa());

            assertThatIllegalStateException().isThrownBy(() -> resultados.evaluation(otra, registro))
                    .withMessageContaining("no es el que escribió el cierre");
        }

        @Test
        @DisplayName("unos resultados sin la plantilla congelada no caben en un documento")
        void sinPlantilla() {
            ReportDocument base = UnDocumento.CUALQUIERA;
            CalibrationResults resultados = CalibrationResults.of(
                    calculada(snapshot, completa(patron(UUID.randomUUID(), "0.3")), ServiceResult.OPERATIVO));

            assertThatIllegalArgumentException().isThrownBy(() -> new ReportDocument(base.version(), base.orden(),
                    base.cliente(), base.equipo(), base.verificaciones(), base.empresa(), base.ingeniero(),
                    base.huellaFirmaIngeniero(), base.pasos(), base.patrones(), null, resultados));
        }

        /** Los mismos resultados con un trozo quitado: lo que un documento ajeno o truncado traería. */
        private CalibrationResults sin(CalibrationResults r, UnaryOperator<CalibrationResults.Parametro> quitar) {
            return new CalibrationResults(r.puntosTotales(), r.puntosCompletos(), r.obsoletos(), r.huerfanos(),
                    r.hayNoConforme(), r.faltantes(), r.parametros().stream().map(quitar).toList());
        }

        @Test
        @DisplayName("si falta un solo punto, una sola prueba o un solo patron en los resultados, tampoco se tapa el"
                + " hueco")
        void unTrozoQueFalta() {
            CalibrationRecord registro = completa(patron(UUID.randomUUID(), "0.3"));
            CalibrationResults resultados = CalibrationResults.of(calculada(snapshot, registro, ServiceResult.OPERATIVO));

            CalibrationResults sinPunto = sin(resultados, p -> new CalibrationResults.Parametro(p.id(), p.obsoleto(),
                    p.idPatron(), p.patrones(), p.pruebas().stream()
                            .map(t -> new CalibrationResults.Prueba(t.id(),
                                    t.puntos().subList(0, t.puntos().size() - 1)))
                            .toList()));
            CalibrationResults sinPrueba = sin(resultados, p -> new CalibrationResults.Parametro(p.id(), p.obsoleto(),
                    p.idPatron(), p.patrones(), p.pruebas().subList(0, p.pruebas().size() - 1)));
            CalibrationResults sinPatron = sin(resultados, p -> new CalibrationResults.Parametro(p.id(), p.obsoleto(),
                    p.idPatron(), List.of(), p.pruebas()));

            assertThatIllegalStateException().isThrownBy(() -> sinPunto.evaluation(snapshot, registro))
                    .withMessageContaining("el punto");
            assertThatIllegalStateException().isThrownBy(() -> sinPrueba.evaluation(snapshot, registro))
                    .withMessageContaining("la prueba");
            assertThatIllegalStateException().isThrownBy(() -> sinPatron.evaluation(snapshot, registro))
                    .withMessageContaining("el patrón");
            // Y los completos se leen: el hueco es lo unico que falla.
            assertThat(resultados.evaluation(snapshot, registro).parametros()).hasSize(1);
        }
    }
}

package com.malphasos.malphasos.report.application.calibration;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.PointEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluator;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** La lectura de una calibración contra su plantilla: completitud, obsolescencia, resultados y lo que falta. */
class CalibrationEvaluatorTest {

    private static final LocalDate HOY = LocalDate.of(2026, 12, 10);
    private static final AmbientConditions CONDICIONES = new AmbientConditions(
            new BigDecimal("20"), new BigDecimal("20.5"), new BigDecimal("55"), new BigDecimal("56"), null);

    private final CalibrationTemplate plantilla = UnaPlantilla.completa();
    private final CalibrationSnapshot snapshot = UnaFotografia.de(plantilla);
    private final UUID parametro = plantilla.getParametros().getFirst().id();

    private static BigDecimal d(String valor) {
        return new BigDecimal(valor);
    }

    private static CalibrationStandardCopy patron(UUID id, String incertidumbre, String k, LocalDate vencimiento) {
        return new CalibrationStandardCopy(id, false, HOY, "Patron " + id.toString().substring(0, 4), null, "S-1",
                "CAL-1", vencimiento, null, null, null, null, null, null, d(incertidumbre), d(k));
    }

    private static CalibrationStandardCopy patron(UUID id, String incertidumbre) {
        return patron(id, incertidumbre, "2", LocalDate.of(2027, 1, 1));
    }

    private PointRecord lecturasDe(CalibrationShape forma, int posicion, UUID patron, String... valores) {
        List<PointReading> lecturas = new ArrayList<>();
        for (int i = 0; i < valores.length; i++) {
            lecturas.add(new PointReading(i + 1, d(valores[i])));
        }

        return new PointRecord(UnaPlantilla.punto(plantilla, 0, forma, posicion).id(), patron, lecturas);
    }

    /** Todos los puntos de la plantilla con lecturas, y un patron. */
    private List<PointRecord> todosLosPuntos(UUID patron) {
        return List.of(
                lecturasDe(CalibrationShape.EXACTITUD, 0, patron, "20.1"),
                lecturasDe(CalibrationShape.EXACTITUD, 1, patron, "37.2"),
                lecturasDe(CalibrationShape.POSICIONES, 0, patron, "100.1"),
                lecturasDe(CalibrationShape.POSICIONES, 1, patron, "100.0"),
                lecturasDe(CalibrationShape.REPETIBILIDAD, 0, patron, "37.0", "37.1", "37.2"));
    }

    private CalibrationRecord registro(AmbientConditions condiciones, ParameterRecord... parametros) {
        return new CalibrationRecord(condiciones, List.of(parametros));
    }

    private ParameterRecord parametroCompleto(UUID idPatron, CalibrationStandardCopy... patrones) {
        return new ParameterRecord(parametro, UnaPlantilla.UNIDAD, d("0.1"), List.of(patrones),
                todosLosPuntos(idPatron));
    }

    private CalibrationEvaluation evaluar(CalibrationRecord registro) {
        return CalibrationEvaluator.evaluate(snapshot, registro, Map.of(), HOY);
    }

    private PointEvaluation punto(CalibrationEvaluation evaluacion, CalibrationShape forma, int posicion) {
        UUID id = UnaPlantilla.punto(plantilla, 0, forma, posicion).id();

        return evaluacion.parametros().getFirst().pruebas().stream()
                .flatMap(prueba -> prueba.puntos().stream())
                .filter(p -> p.id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    @Nested
    @DisplayName("Un reporte sin nada registrado")
    class Vacio {

        @Test
        @DisplayName("enseña la plantilla entera, sin resultados, y dice todo lo que falta")
        void ensenaLaPlantilla() {
            CalibrationEvaluation evaluacion = evaluar(CalibrationRecord.empty());

            assertThat(evaluacion.parametros()).hasSize(1);
            assertThat(evaluacion.parametros().getFirst().pruebas()).hasSize(3);
            assertThat(evaluacion.puntosTotales()).isEqualTo(5);
            assertThat(evaluacion.puntosCompletos()).isZero();
            assertThat(evaluacion.completo()).isFalse();
            assertThat(evaluacion.faltantes()).anyMatch(f -> f.contains("temperatura inicial"))
                    .anyMatch(f -> f.contains("humedad final"))
                    .anyMatch(f -> f.contains("falta la resolucion"))
                    .anyMatch(f -> f.contains("falta elegir un patron"))
                    .anyMatch(f -> f.contains("faltan lecturas en 5 de 5"));
            assertThat(punto(evaluacion, CalibrationShape.EXACTITUD, 0).resultado()).isNull();
        }
    }

    @Nested
    @DisplayName("Un reporte completo")
    class Completo {

        private final UUID idPatron = UUID.randomUUID();

        @Test
        @DisplayName("no le falta nada, y cada punto trae su resultado")
        void completo() {
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES, parametroCompleto(idPatron, patron(idPatron, "0.3"))));

            assertThat(evaluacion.faltantes()).isEmpty();
            assertThat(evaluacion.completo()).isTrue();
            assertThat(evaluacion.puntosCompletos()).isEqualTo(5);
            assertThat(evaluacion.obsoletos()).isZero();
            assertThat(evaluacion.hayNoConforme()).isFalse();
            evaluacion.parametros().getFirst().pruebas().forEach(
                    prueba -> prueba.puntos().forEach(p -> assertThat(p.resultado()).isNotNull()));
        }

        @Test
        @DisplayName("la exactitud calcula el error contra el valor del punto")
        void exactitud() {
            PointEvaluation punto = punto(
                    evaluar(registro(CONDICIONES, parametroCompleto(idPatron, patron(idPatron, "0.3")))),
                    CalibrationShape.EXACTITUD, 1);

            assertThat(punto.resultado().media()).isEqualByComparingTo("37.2");
            assertThat(punto.resultado().error()).isEqualByComparingTo("0.2");
            assertThat(punto.resultado().conforme()).isTrue();
            assertThat(punto.resultado().desviacion()).isNull();
        }

        @Test
        @DisplayName("las posiciones calculan el error contra la carga, no contra un valor del punto")
        void posiciones() {
            PointEvaluation centro = punto(
                    evaluar(registro(CONDICIONES, parametroCompleto(idPatron, patron(idPatron, "0.3")))),
                    CalibrationShape.POSICIONES, 0);

            assertThat(centro.valor()).isNull();
            assertThat(centro.posicion()).isEqualTo("Centro");
            assertThat(centro.resultado().error()).isEqualByComparingTo("0.1");
            // EMP 0,2 con un error de 0,1: conforme.
            assertThat(centro.resultado().conforme()).isTrue();
        }

        @Test
        @DisplayName("la repetibilidad trae s y la componente s/raiz(n)")
        void repetibilidad() {
            PointEvaluation punto = punto(
                    evaluar(registro(CONDICIONES, parametroCompleto(idPatron, patron(idPatron, "0.3")))),
                    CalibrationShape.REPETIBILIDAD, 0);

            assertThat(punto.resultado().lecturas()).isEqualTo(3);
            assertThat(punto.resultado().desviacion()).isEqualByComparingTo("0.1");
            assertThat(punto.resultado().uRepetibilidad().doubleValue()).isCloseTo(0.1 / Math.sqrt(3), org.assertj.core.data.Offset.offset(1e-9));
            assertThat(punto.impreso().desviacion()).isEqualByComparingTo("0.10");
        }

        @Test
        @DisplayName("un punto fuera del EMP lo dice, y con eso el equipo no puede quedar operativo")
        void noConforme() {
            List<PointRecord> puntos = new ArrayList<>(todosLosPuntos(idPatron));
            puntos.set(0, lecturasDe(CalibrationShape.EXACTITUD, 0, idPatron, "20.6"));
            ParameterRecord parametroRecord = new ParameterRecord(parametro, UnaPlantilla.UNIDAD, d("0.1"),
                    List.of(patron(idPatron, "0.3")), puntos);

            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES, parametroRecord));

            assertThat(punto(evaluacion, CalibrationShape.EXACTITUD, 0).resultado().conforme()).isFalse();
            assertThat(evaluacion.hayNoConforme()).isTrue();
        }

        @Test
        @DisplayName("la presion es opcional: con las otras cuatro condiciones no falta nada")
        void presionOpcional() {
            assertThat(CONDICIONES.presion()).isNull();
            assertThat(evaluar(registro(CONDICIONES, parametroCompleto(idPatron, patron(idPatron, "0.3")))).completo()).isTrue();
        }

        @Test
        @DisplayName("sin las condiciones, aunque todo lo demas este, no esta completo")
        void sinCondiciones() {
            CalibrationEvaluation evaluacion = evaluar(
                    registro(AmbientConditions.empty(), parametroCompleto(idPatron, patron(idPatron, "0.3"))));

            assertThat(evaluacion.completo()).isFalse();
            assertThat(evaluacion.faltantes()).hasSize(4).allMatch(f -> f.startsWith("Condiciones ambientales"));
        }

        @Test
        @DisplayName("el certificado vencido se dice por patron, contra el dia de la lectura")
        void vigencia() {
            UUID vencido = UUID.randomUUID();
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES, new ParameterRecord(parametro,
                    UnaPlantilla.UNIDAD, d("0.1"),
                    List.of(patron(idPatron, "0.3"), patron(vencido, "0.1", "2", HOY.minusDays(1))), todosLosPuntos(null))));

            assertThat(evaluacion.parametros().getFirst().patrones())
                    .extracting(p -> p.copia().id(), p -> p.vigente())
                    .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(idPatron, true),
                            org.assertj.core.groups.Tuple.tuple(vencido, false));
        }
    }

    @Nested
    @DisplayName("Con varios patrones en un parametro")
    class VariosPatrones {

        private final UUID chico = UUID.fromString("00000000-0000-0000-0000-000000000001");
        private final UUID grande = UUID.fromString("00000000-0000-0000-0000-000000000002");

        private ParameterRecord con(UUID patronDelPunto, CalibrationStandardCopy... patrones) {
            return new ParameterRecord(parametro, UnaPlantilla.UNIDAD, d("0.1"), List.of(patrones),
                    todosLosPuntos(patronDelPunto));
        }

        @Test
        @DisplayName("sin decir cual, manda el de mayor U/k: nunca el mas favorable")
        void mandaElMayor() {
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES,
                    con(null, patron(chico, "0.1"), patron(grande, "0.8"))));

            PointEvaluation punto = punto(evaluacion, CalibrationShape.EXACTITUD, 0);
            assertThat(punto.idPatronUsado()).isEqualTo(grande);
            assertThat(punto.resultado().uPatron()).isEqualByComparingTo("0.4");
        }

        @Test
        @DisplayName("el mismo resultado sin importar en que orden se eligieron los patrones")
        void sinImportarElOrden() {
            CalibrationEvaluation uno = evaluar(registro(CONDICIONES,
                    con(null, patron(chico, "0.5"), patron(grande, "0.5"))));
            CalibrationEvaluation otro = evaluar(registro(CONDICIONES,
                    con(null, patron(grande, "0.5"), patron(chico, "0.5"))));

            // Con empate manda el identificador mas bajo, que es lo que el guardado conserva.
            assertThat(punto(uno, CalibrationShape.EXACTITUD, 0).idPatronUsado()).isEqualTo(chico);
            assertThat(punto(otro, CalibrationShape.EXACTITUD, 0).idPatronUsado()).isEqualTo(chico);
        }

        @Test
        @DisplayName("si el punto dice con cual se tomo, cuenta ese, aunque haya uno mayor")
        void elDelPunto() {
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES,
                    con(chico, patron(chico, "0.1"), patron(grande, "0.8"))));

            PointEvaluation punto = punto(evaluacion, CalibrationShape.EXACTITUD, 0);
            assertThat(punto.idPatronUsado()).isEqualTo(chico);
            assertThat(punto.resultado().uPatron()).isEqualByComparingTo("0.05");
        }

        @Test
        @DisplayName("la U del punto crece con el patron de mayor incertidumbre")
        void laUCrece() {
            PointEvaluation conChico = punto(evaluar(registro(CONDICIONES, con(chico, patron(chico, "0.1")))),
                    CalibrationShape.EXACTITUD, 0);
            PointEvaluation conGrande = punto(evaluar(registro(CONDICIONES,
                    con(null, patron(chico, "0.1"), patron(grande, "0.8")))), CalibrationShape.EXACTITUD, 0);

            assertThat(conGrande.resultado().uExpandida()).isGreaterThan(conChico.resultado().uExpandida());
        }
    }

    @Nested
    @DisplayName("Lo que falta en un parametro")
    class Faltantes {

        private final UUID idPatron = UUID.randomUUID();

        @Test
        @DisplayName("una lectura menos de las que declara la repetibilidad deja el punto incompleto y sin resultado")
        void lecturaMenos() {
            List<PointRecord> puntos = new ArrayList<>(todosLosPuntos(idPatron));
            puntos.set(4, lecturasDe(CalibrationShape.REPETIBILIDAD, 0, idPatron, "37.0", "37.1"));

            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES, new ParameterRecord(parametro,
                    UnaPlantilla.UNIDAD, d("0.1"), List.of(patron(idPatron, "0.3")), puntos)));

            PointEvaluation punto = punto(evaluacion, CalibrationShape.REPETIBILIDAD, 0);
            assertThat(punto.completo()).isFalse();
            assertThat(punto.resultado()).isNull();
            assertThat(punto.lecturas()).hasSize(2);
            assertThat(evaluacion.puntosCompletos()).isEqualTo(4);
            assertThat(evaluacion.faltantes()).anyMatch(f -> f.contains("faltan lecturas en 1 de 5"));
        }

        @Test
        @DisplayName("sin patron no hay incertidumbre: los puntos se enseñan completos pero sin resultado")
        void sinPatron() {
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES,
                    new ParameterRecord(parametro, UnaPlantilla.UNIDAD, d("0.1"), List.of(), todosLosPuntos(null))));

            assertThat(evaluacion.puntosCompletos()).isEqualTo(5);
            assertThat(punto(evaluacion, CalibrationShape.EXACTITUD, 0).resultado()).isNull();
            assertThat(evaluacion.faltantes()).containsExactly("«Temperatura»: falta elegir un patron");
        }

        @Test
        @DisplayName("un parametro con solo el patron elegido dice que falta la resolucion y las lecturas")
        void soloElPatron() {
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES, new ParameterRecord(parametro,
                    UnaPlantilla.UNIDAD, null, List.of(patron(idPatron, "0.3")), List.of())));

            assertThat(evaluacion.faltantes()).containsExactly("«Temperatura»: falta la resolucion del equipo",
                    "«Temperatura»: faltan lecturas en 5 de 5 puntos");
        }
    }

    @Nested
    @DisplayName("Cuando la plantilla cambio despues de registrar")
    class Obsoleto {

        private final UUID idPatron = UUID.randomUUID();

        private CalibrationEvaluation conLecturas(UUID unidad, List<PointRecord> puntos) {
            return evaluar(registro(CONDICIONES, new ParameterRecord(parametro, unidad, d("0.1"),
                    List.of(patron(idPatron, "0.3")), puntos)));
        }

        @Test
        @DisplayName("un punto que la plantilla ya no tiene vuelve obsoleto al parametro y se deja de calcular")
        void puntoDesaparecido() {
            List<PointRecord> puntos = new ArrayList<>(todosLosPuntos(idPatron));
            puntos.set(0, new PointRecord(UUID.randomUUID(), idPatron, List.of(new PointReading(1, d("20.1")))));

            CalibrationEvaluation evaluacion = conLecturas(UnaPlantilla.UNIDAD, puntos);

            assertThat(evaluacion.obsoletos()).isEqualTo(1);
            assertThat(evaluacion.parametros().getFirst().obsoleto()).isTrue();
            assertThat(evaluacion.completo()).isFalse();
            assertThat(evaluacion.faltantes()).anyMatch(f -> f.contains("hay que volver a enviar el parametro"));
            // Ni uno solo se calcula, ni los que siguen siendo de la plantilla: el parametro se reenvia entero.
            evaluacion.parametros().getFirst().pruebas().forEach(
                    prueba -> prueba.puntos().forEach(p -> assertThat(p.resultado()).isNull()));
            assertThat(evaluacion.puntosCompletos()).isZero();
        }

        @Test
        @DisplayName("una unidad distinta a la de la plantilla de hoy tambien lo vuelve obsoleto")
        void otraUnidad() {
            CalibrationEvaluation evaluacion = conLecturas(UUID.randomUUID(), todosLosPuntos(idPatron));

            assertThat(evaluacion.obsoletos()).isEqualTo(1);
            assertThat(evaluacion.completo()).isFalse();
        }

        @Test
        @DisplayName("una lectura mas alla de las que la prueba declara ahora tambien")
        void lecturaDeMas() {
            List<PointRecord> puntos = new ArrayList<>(todosLosPuntos(idPatron));
            puntos.set(0, lecturasDe(CalibrationShape.EXACTITUD, 0, idPatron, "20.1", "20.2"));

            assertThat(conLecturas(UnaPlantilla.UNIDAD, puntos).obsoletos()).isEqualTo(1);
        }

        @Test
        @DisplayName("un parametro que la plantilla ya no tiene es huerfano: se cuenta y no impide cerrar")
        void huerfano() {
            ParameterRecord ajeno = new ParameterRecord(UUID.randomUUID(), UnaPlantilla.UNIDAD, d("0.1"),
                    List.of(patron(idPatron, "0.3")), List.of());

            CalibrationEvaluation evaluacion =
                    evaluar(registro(CONDICIONES, parametroCompleto(idPatron, patron(idPatron, "0.3")), ajeno));

            assertThat(evaluacion.huerfanos()).isEqualTo(1);
            assertThat(evaluacion.obsoletos()).isZero();
            assertThat(evaluacion.completo()).isTrue();
        }

        @Test
        @DisplayName("volver a enviar el parametro lo deja al dia: el reenvio sustituye la tabla entera")
        void reenviar() {
            assertThat(conLecturas(UnaPlantilla.UNIDAD, todosLosPuntos(idPatron)).obsoletos()).isZero();
        }
    }

    @Nested
    @DisplayName("La resolucion anterior")
    class Anterior {

        @Test
        @DisplayName("se sugiere, pero no cuenta como registrada")
        void soloSugerida() {
            CalibrationEvaluation evaluacion = CalibrationEvaluator.evaluate(
                    snapshot, CalibrationRecord.empty(), Map.of(parametro, d("0.01")), HOY);

            assertThat(evaluacion.parametros().getFirst().resolucionAnterior()).isEqualByComparingTo("0.01");
            assertThat(evaluacion.parametros().getFirst().resolucion()).isNull();
            assertThat(evaluacion.faltantes()).anyMatch(f -> f.contains("falta la resolucion"));
        }
    }
}

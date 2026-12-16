package com.malphasos.malphasos.report.application.calibration;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSource;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.PointEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluator;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator;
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
        return new CalibrationStandardCopy(id, UnaPlantilla.UNIDAD, false, HOY, "Patron " + id.toString().substring(0, 4), null, "S-1",
                "CAL-1", vencimiento, null, null, null, null, null, null, d(incertidumbre), d(k));
    }

    private static CalibrationStandardCopy patron(UUID id, String incertidumbre) {
        return patron(id, incertidumbre, "2", LocalDate.of(2027, 1, 1));
    }

    private PointRecord lecturasDe(CalibrationShape forma, int posicion, String... valores) {
        List<PointReading> lecturas = new ArrayList<>();
        for (int i = 0; i < valores.length; i++) {
            lecturas.add(new PointReading(i + 1, d(valores[i])));
        }

        return new PointRecord(UnaPlantilla.punto(plantilla, 0, forma, posicion).id(), null, lecturas);
    }

    /** Todos los puntos de la plantilla con lecturas, y un patron. */
    private List<PointRecord> todosLosPuntos() {
        return List.of(
                lecturasDe(CalibrationShape.EXACTITUD, 0, "20.1"),
                lecturasDe(CalibrationShape.EXACTITUD, 1, "37.2"),
                lecturasDe(CalibrationShape.POSICIONES, 0, "100.1"),
                lecturasDe(CalibrationShape.POSICIONES, 1, "100.0"),
                lecturasDe(CalibrationShape.REPETIBILIDAD, 0, "37.0", "37.1", "37.2"));
    }

    private CalibrationRecord registro(AmbientConditions condiciones, ParameterRecord... parametros) {
        return new CalibrationRecord(condiciones, List.of(parametros));
    }

    private ParameterRecord parametroCompleto(CalibrationStandardCopy... patrones) {
        return new ParameterRecord(parametro, UnaPlantilla.UNIDAD, d("0.1"), List.of(patrones),
                todosLosPuntos());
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
                    .anyMatch(f -> f.contains("falta la resolución"))
                    .anyMatch(f -> f.contains("falta elegir un patrón"))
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
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES, parametroCompleto(patron(idPatron, "0.3"))));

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
                    evaluar(registro(CONDICIONES, parametroCompleto(patron(idPatron, "0.3")))),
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
                    evaluar(registro(CONDICIONES, parametroCompleto(patron(idPatron, "0.3")))),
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
                    evaluar(registro(CONDICIONES, parametroCompleto(patron(idPatron, "0.3")))),
                    CalibrationShape.REPETIBILIDAD, 0);

            assertThat(punto.resultado().lecturas()).isEqualTo(3);
            assertThat(punto.resultado().desviacion()).isEqualByComparingTo("0.1");
            assertThat(punto.resultado().uRepetibilidad().doubleValue()).isCloseTo(0.1 / Math.sqrt(3), org.assertj.core.data.Offset.offset(1e-9));
            assertThat(punto.impreso().desviacion()).isEqualByComparingTo("0.10");
        }

        @Test
        @DisplayName("un punto fuera del EMP lo dice, y con eso el equipo no puede quedar operativo")
        void noConforme() {
            List<PointRecord> puntos = new ArrayList<>(todosLosPuntos());
            puntos.set(0, lecturasDe(CalibrationShape.EXACTITUD, 0, "20.6"));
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
            assertThat(evaluar(registro(CONDICIONES, parametroCompleto(patron(idPatron, "0.3")))).completo()).isTrue();
        }

        @Test
        @DisplayName("sin las condiciones, aunque todo lo demas este, no esta completo")
        void sinCondiciones() {
            CalibrationEvaluation evaluacion = evaluar(
                    registro(AmbientConditions.empty(), parametroCompleto(patron(idPatron, "0.3"))));

            assertThat(evaluacion.completo()).isFalse();
            assertThat(evaluacion.faltantes()).hasSize(4).allMatch(f -> f.startsWith("Condiciones ambientales"));
        }

        @Test
        @DisplayName("el certificado vencido se dice por patron, contra el dia de la lectura")
        void vigencia() {
            UUID vencido = UUID.randomUUID();
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES, new ParameterRecord(parametro,
                    UnaPlantilla.UNIDAD, d("0.1"),
                    List.of(patron(idPatron, "0.3"), patron(vencido, "0.1", "2", HOY.minusDays(1))), todosLosPuntos())));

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

        private ParameterRecord con(CalibrationStandardCopy... patrones) {
            return new ParameterRecord(parametro, UnaPlantilla.UNIDAD, d("0.1"), List.of(patrones),
                    todosLosPuntos());
        }

        @Test
        @DisplayName("manda el de mayor U/k en todos los puntos, nunca el mas favorable")
        void mandaElMayor() {
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES,
                    con(patron(chico, "0.1"), patron(grande, "0.8"))));

            evaluacion.parametros().getFirst().pruebas().forEach(prueba -> prueba.puntos().forEach(punto ->
                    assertThat(punto.resultado().uPatron()).isEqualByComparingTo("0.4")));
        }

        @Test
        @DisplayName("el parametro dice que patron decide: el de mayor U/k, con empate el de identificador mas bajo, y"
                + " ninguno sin patron en su unidad (2026-12-11, lo congela el cierre)")
        void dicePatronQueDecide() {
            assertThat(evaluar(registro(CONDICIONES, con(patron(grande, "0.8"), patron(chico, "0.1"))))
                    .parametros().getFirst().idPatron()).isEqualTo(grande);
            assertThat(evaluar(registro(CONDICIONES, con(patron(grande, "0.5"), patron(chico, "0.5"))))
                    .parametros().getFirst().idPatron()).isEqualTo(chico);
            assertThat(evaluar(registro(CONDICIONES, con())).parametros().getFirst().idPatron()).isNull();
        }

        @Test
        @DisplayName("el mismo resultado sin importar en que orden se eligieron los patrones")
        void sinImportarElOrden() {
            CalibrationEvaluation uno = evaluar(registro(CONDICIONES,
                    con(patron(chico, "0.5"), patron(grande, "0.5"))));
            CalibrationEvaluation otro = evaluar(registro(CONDICIONES,
                    con(patron(grande, "0.5"), patron(chico, "0.5"))));

            assertThat(punto(uno, CalibrationShape.EXACTITUD, 0).resultado())
                    .isEqualTo(punto(otro, CalibrationShape.EXACTITUD, 0).resultado());
        }

        @Test
        @DisplayName("el patron no se elige por punto: ni lo registrado ni lo calculado de un punto lo nombran; un"
                + " punto libre lleva lo que el patron marco, no cual fue (V71)")
        void noSeEligePorPunto() {
            assertThat(java.util.Arrays.stream(PointRecord.class.getRecordComponents()).map(c -> c.getName()))
                    .containsExactly("idPunto", "lecturaPatron", "lecturas", "lecturasPatron");
            assertThat(java.util.Arrays.stream(PointEvaluation.class.getRecordComponents()))
                    .noneMatch(c -> c.getName().toLowerCase().contains("patron") && !c.getName().equals("lecturaPatron")
                            && !c.getName().equals("lecturasPatron"))
                    .noneMatch(c -> c.getType().equals(UUID.class) && !c.getName().equals("id"));
        }

        @Test
        @DisplayName("la U del punto crece con el patron de mayor incertidumbre")
        void laUCrece() {
            PointEvaluation conChico = punto(evaluar(registro(CONDICIONES, con(patron(chico, "0.1")))),
                    CalibrationShape.EXACTITUD, 0);
            PointEvaluation conGrande = punto(evaluar(registro(CONDICIONES,
                    con(patron(chico, "0.1"), patron(grande, "0.8")))), CalibrationShape.EXACTITUD, 0);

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
            List<PointRecord> puntos = new ArrayList<>(todosLosPuntos());
            puntos.set(4, lecturasDe(CalibrationShape.REPETIBILIDAD, 0, "37.0", "37.1"));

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
                    new ParameterRecord(parametro, UnaPlantilla.UNIDAD, d("0.1"), List.of(), todosLosPuntos())));

            assertThat(evaluacion.puntosCompletos()).isEqualTo(5);
            assertThat(punto(evaluacion, CalibrationShape.EXACTITUD, 0).resultado()).isNull();
            assertThat(evaluacion.faltantes()).containsExactly("«Temperatura»: falta elegir un patrón");
        }

        @Test
        @DisplayName("un parametro con solo el patron elegido dice que falta la resolucion y las lecturas")
        void soloElPatron() {
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES, new ParameterRecord(parametro,
                    UnaPlantilla.UNIDAD, null, List.of(patron(idPatron, "0.3")), List.of())));

            assertThat(evaluacion.faltantes()).containsExactly("«Temperatura»: falta la resolución del equipo",
                    "«Temperatura»: faltan lecturas en 5 de 5 puntos");
        }

        @Test
        @DisplayName("la tabla vaciada —resolucion y patron, cero lecturas— solo dice que faltan las lecturas, y no"
                + " calcula nada (2026-12-11)")
        void tablaVaciada() {
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES, new ParameterRecord(parametro,
                    UnaPlantilla.UNIDAD, d("0.1"), List.of(patron(idPatron, "0.3")), List.of())));

            assertThat(evaluacion.faltantes()).containsExactly("«Temperatura»: faltan lecturas en 5 de 5 puntos");
            assertThat(evaluacion.puntosCompletos()).isZero();
            assertThat(evaluacion.completo()).isFalse();
            assertThat(evaluacion.obsoletos()).isZero();
            PointEvaluation exactitud = punto(evaluacion, CalibrationShape.EXACTITUD, 0);
            assertThat(exactitud.lecturas()).isEmpty();
            assertThat(exactitud.resultado()).isNull();
            assertThat(exactitud.impreso()).isNull();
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
            List<PointRecord> puntos = new ArrayList<>(todosLosPuntos());
            puntos.set(0, new PointRecord(UUID.randomUUID(), null, List.of(new PointReading(1, d("20.1")))));

            CalibrationEvaluation evaluacion = conLecturas(UnaPlantilla.UNIDAD, puntos);

            assertThat(evaluacion.obsoletos()).isEqualTo(1);
            assertThat(evaluacion.parametros().getFirst().obsoleto()).isTrue();
            assertThat(evaluacion.completo()).isFalse();
            assertThat(evaluacion.faltantes()).anyMatch(f -> f.contains("hay que volver a enviar el parámetro"));
            // Ni uno solo se calcula, ni los que siguen siendo de la plantilla: el parametro se reenvia entero.
            evaluacion.parametros().getFirst().pruebas().forEach(
                    prueba -> prueba.puntos().forEach(p -> assertThat(p.resultado()).isNull()));
            assertThat(evaluacion.puntosCompletos()).isZero();
        }

        @Test
        @DisplayName("una unidad distinta a la de la plantilla de hoy tambien lo vuelve obsoleto")
        void otraUnidad() {
            CalibrationEvaluation evaluacion = conLecturas(UUID.randomUUID(), todosLosPuntos());

            assertThat(evaluacion.obsoletos()).isEqualTo(1);
            assertThat(evaluacion.completo()).isFalse();
        }

        @Test
        @DisplayName("una lectura mas alla de las que la prueba declara ahora tambien")
        void lecturaDeMas() {
            List<PointRecord> puntos = new ArrayList<>(todosLosPuntos());
            puntos.set(0, lecturasDe(CalibrationShape.EXACTITUD, 0, "20.1", "20.2"));

            assertThat(conLecturas(UnaPlantilla.UNIDAD, puntos).obsoletos()).isEqualTo(1);
        }

        @Test
        @DisplayName("un parametro que la plantilla ya no tiene es huerfano: se cuenta y no impide cerrar")
        void huerfano() {
            ParameterRecord ajeno = new ParameterRecord(UUID.randomUUID(), UnaPlantilla.UNIDAD, d("0.1"),
                    List.of(patron(idPatron, "0.3")), List.of());

            CalibrationEvaluation evaluacion =
                    evaluar(registro(CONDICIONES, parametroCompleto(patron(idPatron, "0.3")), ajeno));

            assertThat(evaluacion.huerfanos()).isEqualTo(1);
            assertThat(evaluacion.obsoletos()).isZero();
            assertThat(evaluacion.completo()).isTrue();
        }

        @Test
        @DisplayName("volver a enviar el parámetro lo deja al dia: el reenvio sustituye la tabla entera")
        void reenviar() {
            assertThat(conLecturas(UnaPlantilla.UNIDAD, todosLosPuntos()).obsoletos()).isZero();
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
            assertThat(evaluacion.faltantes()).anyMatch(f -> f.contains("falta la resolución"));
        }
    }

    @Nested
    @DisplayName("Los patrones copiados en otra unidad y los vencidos")
    class PatronesCaducados {

        private final UUID idPatron = UUID.randomUUID();

        private CalibrationStandardCopy enOtraUnidad(UUID id) {
            CalibrationStandardCopy base = patron(id, "0.3");

            return new CalibrationStandardCopy(base.id(), UUID.randomUUID(), false, base.copiado(), base.nombre(),
                    base.marca(), base.serie(), base.certificado(), base.vencimiento(), base.modelo(),
                    base.codigoInterno(), base.rango(), base.resolucion(), base.fechaCalibracion(),
                    base.empresaCalibradora(), base.incertidumbre(), base.factorCobertura());
        }

        @Test
        @DisplayName("un patron copiado en otra unidad no entra al presupuesto: sin otro, el punto queda sin resultado")
        void noEntraAlPresupuesto() {
            CalibrationEvaluation evaluacion =
                    evaluar(registro(CONDICIONES, parametroCompleto(enOtraUnidad(idPatron))));

            assertThat(punto(evaluacion, CalibrationShape.EXACTITUD, 0).resultado()).isNull();
            assertThat(evaluacion.parametros().getFirst().patrones()).singleElement()
                    .satisfies(patron -> assertThat(patron.otraUnidad()).isTrue());
        }

        @Test
        @DisplayName("y bloquea el cierre aunque haya otro patron bueno: hay que elegirlo otra vez")
        void bloqueaElCierre() {
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES,
                    parametroCompleto(patron(idPatron, "0.3"), enOtraUnidad(UUID.randomUUID()))));

            assertThat(evaluacion.completo()).isFalse();
            assertThat(evaluacion.faltantes()).singleElement().asString().contains("otra unidad");
            // El bueno si calcula: solo el copiado en otra unidad queda fuera del presupuesto.
            assertThat(punto(evaluacion, CalibrationShape.EXACTITUD, 0).resultado().uPatron())
                    .isEqualByComparingTo("0.15");
        }

        @Test
        @DisplayName("un certificado vencido el dia de la lectura es un faltante: lo que se muestra completo es lo que cierra")
        void vencidoEsFaltante() {
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES,
                    parametroCompleto(patron(idPatron, "0.3", "2", HOY.minusDays(1)))));

            assertThat(evaluacion.completo()).isFalse();
            assertThat(evaluacion.faltantes()).singleElement().asString().contains("venció");
        }

        @Test
        @DisplayName("el ultimo dia de vigencia todavia vale")
        void ultimoDia() {
            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES,
                    parametroCompleto(patron(idPatron, "0.3", "2", HOY))));

            assertThat(evaluacion.completo()).isTrue();
        }

        @Test
        @DisplayName("un huerfano con el certificado vencido no impide cerrar: la plantilla ya no lo tiene")
        void huerfanoVencido() {
            ParameterRecord ajeno = new ParameterRecord(UUID.randomUUID(), UnaPlantilla.UNIDAD, d("0.1"),
                    List.of(patron(UUID.randomUUID(), "0.3", "2", HOY.minusYears(1))), List.of());

            CalibrationEvaluation evaluacion = evaluar(registro(CONDICIONES,
                    parametroCompleto(patron(idPatron, "0.3")), ajeno));

            assertThat(evaluacion.huerfanos()).isEqualTo(1);
            assertThat(evaluacion.completo()).isTrue();
        }
    }

    @Nested
    @DisplayName("Segun el resultado con que se cierra")
    class SegunElResultado {

        private final UUID idPatron = UUID.randomUUID();

        private CalibrationEvaluation evaluar(CalibrationRecord registro, ServiceResult resultado) {
            return CalibrationEvaluator.evaluate(snapshot, registro, Map.of(), HOY, resultado);
        }

        private CalibrationRecord soloElPatron(LocalDate vencimiento) {
            return registro(CONDICIONES, new ParameterRecord(parametro, UnaPlantilla.UNIDAD, null,
                    List.of(patron(idPatron, "0.3", "2", vencimiento)), List.of()));
        }

        @Test
        @DisplayName("fuera de servicio exime de las lecturas y de la resolucion")
        void fueraDeServicioEximeLasLecturas() {
            CalibrationEvaluation evaluacion =
                    evaluar(soloElPatron(HOY.plusYears(1)), ServiceResult.FUERA_DE_SERVICIO);

            assertThat(evaluacion.completo()).isTrue();
            // Sin resultado de fuera de servicio, lo mismo si faltaria todo.
            assertThat(evaluar(soloElPatron(HOY.plusYears(1)), ServiceResult.OPERATIVO).faltantes())
                    .anyMatch(f -> f.contains("falta la resolución")).anyMatch(f -> f.contains("faltan lecturas"));
        }

        @Test
        @DisplayName("pero no de las cuatro condiciones ambientales")
        void noEximeLasCondiciones() {
            CalibrationRecord sinCondiciones = new CalibrationRecord(AmbientConditions.empty(), List.of(
                    new ParameterRecord(parametro, UnaPlantilla.UNIDAD, null, List.of(patron(idPatron, "0.3")),
                            List.of())));

            assertThat(evaluar(sinCondiciones, ServiceResult.FUERA_DE_SERVICIO).faltantes())
                    .anyMatch(f -> f.contains("temperatura inicial")).anyMatch(f -> f.contains("humedad final"));
        }

        @Test
        @DisplayName("ni de un patron por parametro, ni de su vigencia")
        void noEximeElPatronNiLaVigencia() {
            assertThat(evaluar(registro(CONDICIONES), ServiceResult.FUERA_DE_SERVICIO).faltantes())
                    .containsExactly("«Temperatura»: falta elegir un patrón");
            assertThat(evaluar(soloElPatron(HOY.minusDays(1)), ServiceResult.FUERA_DE_SERVICIO).faltantes())
                    .singleElement().asString().contains("venció");
        }

        @Test
        @DisplayName("un parametro con lecturas obsoletas no impide cerrar fuera de servicio: no se toman lecturas")
        void obsoletoNoImpide() {
            CalibrationRecord enOtraUnidad = registro(CONDICIONES, new ParameterRecord(parametro, UUID.randomUUID(),
                    d("0.1"), List.of(), List.of()));

            // Sin patron valido en la unidad de hoy sigue faltando el patron, pero no el reenvio del parametro.
            assertThat(evaluar(enOtraUnidad, ServiceResult.FUERA_DE_SERVICIO).faltantes())
                    .noneMatch(f -> f.contains("volver a enviar"));
        }

        @Test
        @DisplayName("un punto fuera del EMP impide operativo y lo dice entre lo que falta, pero no impide los otros")
        void noConformeImpideOperativo() {
            // 21,0 donde se esperaba 20: un error de 1 con un EMP de 0,5.
            List<PointRecord> puntos = new ArrayList<>(todosLosPuntos());
            puntos.set(0, lecturasDe(CalibrationShape.EXACTITUD, 0, "21.0"));
            CalibrationRecord registro = registro(CONDICIONES, new ParameterRecord(parametro, UnaPlantilla.UNIDAD,
                    d("0.1"), List.of(patron(idPatron, "0.3")), puntos));

            CalibrationEvaluation operativo = evaluar(registro, ServiceResult.OPERATIVO);

            assertThat(operativo.hayNoConforme()).isTrue();
            assertThat(operativo.completo()).isFalse();
            assertThat(operativo.faltantes()).singleElement().asString().contains("operativo");
            assertThat(evaluar(registro, ServiceResult.OPERATIVO_CON_RESTRICCIONES).completo()).isTrue();
            assertThat(evaluar(registro, ServiceResult.FUERA_DE_SERVICIO).completo()).isTrue();
            // Sin decir el resultado todavia, tampoco se avisa: no se sabe con cual se cerrara.
            assertThat(CalibrationEvaluator.evaluate(snapshot, registro, Map.of(), HOY).completo()).isTrue();
        }
    }

    @Nested
    @DisplayName("Los puntos libres, contra la lectura del patron (V71)")
    class PuntosLibres {

        private final UUID idParametro = UUID.randomUUID();
        private final UUID libre = UUID.randomUUID();
        private final UUID otroLibre = UUID.randomUUID();
        private final UUID nominal = UUID.randomUUID();
        private final UUID centro = UUID.randomUUID();
        private final UUID borde = UUID.randomUUID();
        private final UUID repetido = UUID.randomUUID();
        private final UUID idPatron = UUID.randomUUID();

        /**
         * Exactitud con dos puntos libres —X1 y X2, EMP 1— y uno con nominal de 37 (EMP 0,5); posiciones con una
         * carga de 100; y repetibilidad de {@code repeticiones} lecturas en un punto libre R1 con EMP 1.
         */
        private CalibrationSnapshot plantilla(int repeticiones) {
            return new CalibrationSnapshot("Comparacion directa", List.of(new CalibrationSnapshot.Parameter(
                    idParametro, "Temperatura", UnaPlantilla.UNIDAD, "°C", false, List.of(
                            new CalibrationSnapshot.Test(UUID.randomUUID(), CalibrationSnapshot.Test.EXACTITUD, 1, null,
                                    List.of(new CalibrationSnapshot.Point(libre, 1, null, null, d("1"), false),
                                            new CalibrationSnapshot.Point(otroLibre, 2, null, null, d("1"), false),
                                            new CalibrationSnapshot.Point(nominal, 3, d("37"), null, d("0.5"), false))),
                            new CalibrationSnapshot.Test(UUID.randomUUID(), CalibrationSnapshot.Test.POSICIONES, 1,
                                    d("100"), List.of(
                                            new CalibrationSnapshot.Point(centro, 1, null, "Centro", d("0.2"), false),
                                            new CalibrationSnapshot.Point(borde, 2, null, "Borde", d("0.2"), false))),
                            new CalibrationSnapshot.Test(UUID.randomUUID(), CalibrationSnapshot.Test.REPETIBILIDAD,
                                    repeticiones, null, List.of(
                                            new CalibrationSnapshot.Point(repetido, 1, null, null, d("1"), false)))))));
        }

        private static PointRecord en(UUID punto, String patron, String... valores) {
            List<PointReading> lecturas = new ArrayList<>();
            for (int i = 0; i < valores.length; i++) {
                lecturas.add(new PointReading(i + 1, d(valores[i])));
            }

            return new PointRecord(punto, patron == null ? null : d(patron), lecturas);
        }

        /** Un punto de repetibilidad con el patrón leído en cada toma, el mismo en todas (2026-12-15). */
        private static PointRecord tomas(UUID punto, String patron, String... valores) {
            List<PointReading> lecturas = new ArrayList<>();
            List<PointReading> patrones = new ArrayList<>();
            for (int i = 0; i < valores.length; i++) {
                lecturas.add(new PointReading(i + 1, d(valores[i])));
                patrones.add(new PointReading(i + 1, d(patron)));
            }

            return new PointRecord(punto, null, lecturas, patrones);
        }

        private CalibrationEvaluation evaluarCon(int repeticiones, String incertidumbre, ServiceResult resultado,
                PointRecord... puntos) {
            return CalibrationEvaluator.evaluate(plantilla(repeticiones), registro(CONDICIONES, new ParameterRecord(
                            idParametro, UnaPlantilla.UNIDAD, d("0.1"), List.of(patron(idPatron, incertidumbre)),
                            List.of(puntos))),
                    Map.of(), HOY, resultado);
        }

        /** Los puntos de la plantilla con todo, salvo los que se sustituyen. */
        private PointRecord[] todos(PointRecord... sustitutos) {
            List<PointRecord> puntos = new ArrayList<>(List.of(
                    en(libre, "19.4", "19.6"),
                    en(otroLibre, "30", "30.2"),
                    en(nominal, null, "37.1"),
                    en(centro, null, "100.1"),
                    en(borde, null, "100.0"),
                    tomas(repetido, "19.4", "20.4", "20.4", "20.4")));
            for (PointRecord sustituto : sustitutos) {
                puntos.replaceAll(p -> p.idPunto().equals(sustituto.idPunto()) ? sustituto : p);
            }

            return puntos.toArray(PointRecord[]::new);
        }

        private static PointEvaluation de(CalibrationEvaluation evaluacion, UUID id) {
            return evaluacion.parametros().getFirst().pruebas().stream()
                    .flatMap(prueba -> prueba.puntos().stream())
                    .filter(p -> p.id().equals(id))
                    .findFirst()
                    .orElseThrow();
        }

        @Test
        @DisplayName("con todo registrado no falta nada, y cada punto dice contra que se calculo")
        void completo() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos());

            assertThat(evaluacion.faltantes()).isEmpty();
            assertThat(evaluacion.puntosCompletos()).isEqualTo(6);
            assertThat(de(evaluacion, libre).referencia()).isEqualByComparingTo("19.4");
            assertThat(de(evaluacion, libre).lecturaPatron()).isEqualByComparingTo("19.4");
            assertThat(de(evaluacion, libre).valor()).isNull();
            assertThat(de(evaluacion, libre).resultado().error()).isEqualByComparingTo("0.2");
        }

        @Test
        @DisplayName("el nominal sigue mandando en su punto, y la carga en las posiciones")
        void nominalYCarga() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos());

            assertThat(de(evaluacion, nominal).referencia()).isEqualByComparingTo("37");
            assertThat(de(evaluacion, nominal).lecturaPatron()).isNull();
            assertThat(de(evaluacion, nominal).resultado().error()).isEqualByComparingTo("0.1");
            assertThat(de(evaluacion, centro).referencia()).isEqualByComparingTo("100");
            assertThat(de(evaluacion, centro).resultado().error()).isEqualByComparingTo("0.1");
        }

        @Test
        @DisplayName("p = 19,4 y EMP 1: 20,4 tres veces es conforme en el borde exacto, |61,2 - 58,2| = 3,0")
        void enElBorde() {
            PointEvaluation punto = de(evaluarCon(3, "0.3", null, todos()), repetido);

            assertThat(punto.resultado().error()).isEqualByComparingTo("1.0");
            assertThat(punto.resultado().conforme()).isTrue();
        }

        @Test
        @DisplayName("p = 19,4 y EMP 1: 20,5, 20,4 y 20,4 ya no lo es")
        void pasadoElBorde() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null,
                    todos(tomas(repetido, "19.4", "20.5", "20.4", "20.4")));

            assertThat(de(evaluacion, repetido).resultado().conforme()).isFalse();
            assertThat(evaluacion.hayNoConforme()).isTrue();
        }

        @Test
        @DisplayName("la R1 de la maqueta: patron 19,4 y diez lecturas que promedian 20,48 dan E = +1,08, s = 0,042 y"
                + " U = 0,31")
        void laMaqueta() {
            PointEvaluation punto = de(evaluarCon(10, "0.3", null, todos(tomas(repetido, "19.4",
                    "20.5", "20.5", "20.4", "20.5", "20.5", "20.5", "20.4", "20.5", "20.5", "20.5"))), repetido);

            assertThat(punto.impreso().media()).isEqualByComparingTo("20.48");
            assertThat(punto.impreso().error()).isEqualByComparingTo("1.08");
            assertThat(punto.impreso().desviacion()).isEqualByComparingTo("0.042");
            assertThat(punto.impreso().uExpandida()).isEqualByComparingTo("0.31");
        }

        @Test
        @DisplayName("un punto libre sin la lectura del patron esta incompleto, sin resultado, y lo dice aparte de las"
                + " lecturas")
        void sinLaLecturaDelPatron() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos(en(libre, null, "19.6")));

            PointEvaluation punto = de(evaluacion, libre);
            assertThat(punto.completo()).isFalse();
            assertThat(punto.referencia()).isNull();
            assertThat(punto.resultado()).isNull();
            assertThat(punto.lecturas()).hasSize(1);
            assertThat(evaluacion.puntosCompletos()).isEqualTo(5);
            assertThat(evaluacion.faltantes())
                    .containsExactly("«Temperatura»: falta la lectura del patrón en 1 punto libre");
        }

        @Test
        @DisplayName("dos puntos libres sin la lectura del patron se cuentan juntos")
        void dosSinLaLecturaDelPatron() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null,
                    todos(en(libre, null, "19.6"), en(repetido, null, "20.4", "20.4", "20.4")));

            assertThat(evaluacion.faltantes())
                    .containsExactly("«Temperatura»: falta la lectura del patrón en 2 puntos libres");
        }

        @Test
        @DisplayName("un punto libre con solo la lectura del patron la enseña, y le faltan las lecturas del equipo")
        void soloLaLecturaDelPatron() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos(en(libre, "19.4")));

            PointEvaluation punto = de(evaluacion, libre);
            assertThat(punto.lecturaPatron()).isEqualByComparingTo("19.4");
            assertThat(punto.referencia()).isEqualByComparingTo("19.4");
            assertThat(punto.completo()).isFalse();
            assertThat(punto.resultado()).isNull();
            assertThat(evaluacion.faltantes()).containsExactly("«Temperatura»: faltan lecturas en 1 de 6 puntos");
        }

        @Test
        @DisplayName("sin registrar nada faltan las lecturas de todos y la del patron de los tres libres")
        void sinNada() {
            CalibrationEvaluation evaluacion = CalibrationEvaluator.evaluate(plantilla(3), registro(CONDICIONES,
                    new ParameterRecord(idParametro, UnaPlantilla.UNIDAD, null, List.of(patron(idPatron, "0.3")),
                            List.of())), Map.of(), HOY);

            assertThat(evaluacion.faltantes())
                    .contains("«Temperatura»: faltan lecturas en 6 de 6 puntos",
                            "«Temperatura»: falta la lectura del patrón en 3 puntos libres");
        }

        @Test
        @DisplayName("fuera de servicio exime de la lectura del patron, como de las del equipo")
        void fueraDeServicio() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", ServiceResult.FUERA_DE_SERVICIO,
                    todos(en(libre, null, "19.6")));

            assertThat(evaluacion.faltantes()).isEmpty();
        }

        @Test
        @DisplayName("una lectura del patron en un punto con nominal vuelve obsoleto al parametro")
        void enUnPuntoConNominal() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos(en(nominal, "36.9", "37.1")));

            assertThat(evaluacion.obsoletos()).isEqualTo(1);
            assertThat(evaluacion.parametros().getFirst().obsoleto()).isTrue();
            assertThat(de(evaluacion, nominal).resultado()).isNull();
            assertThat(de(evaluacion, libre).resultado()).isNull();
            assertThat(evaluacion.faltantes()).anyMatch(f -> f.contains("hay que volver a enviar el parámetro"));
        }

        @Test
        @DisplayName("una lectura del patron en una posicion tambien")
        void enUnaPosicion() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos(en(centro, "99.9", "100.1")));

            assertThat(evaluacion.parametros().getFirst().obsoleto()).isTrue();
            assertThat(de(evaluacion, centro).resultado()).isNull();
        }

        @Test
        @DisplayName("una lectura del patron que sobra no desplaza la referencia: el nominal y la carga siguen siendo p")
        void laLecturaQueSobraNoEsLaReferencia() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null,
                    todos(en(nominal, "36.9", "37.1"), en(centro, "99.9", "100.1")));

            assertThat(de(evaluacion, nominal).lecturaPatron()).isEqualByComparingTo("36.9");
            assertThat(de(evaluacion, nominal).referencia()).isEqualByComparingTo("37");
            assertThat(de(evaluacion, centro).lecturaPatron()).isEqualByComparingTo("99.9");
            assertThat(de(evaluacion, centro).referencia()).isEqualByComparingTo("100");
        }

        @Test
        @DisplayName("con todas sus lecturas y sin la del patron un punto libre no esta completo, aunque no haya calculo"
                + " que lo delate")
        void sinReferenciaNoEstaCompleto() {
            // Sin patron elegido el calculador no se llama: lo unico que puede decir que el punto esta incompleto es
            // la falta de referencia, no un fallo al calcular sin ella.
            CalibrationEvaluation evaluacion = CalibrationEvaluator.evaluate(plantilla(3), registro(CONDICIONES,
                    new ParameterRecord(idParametro, UnaPlantilla.UNIDAD, d("0.1"), List.of(),
                            List.of(todos(en(libre, null, "19.6"))))), Map.of(), HOY);

            PointEvaluation punto = de(evaluacion, libre);
            assertThat(punto.lecturas()).hasSize(1);
            assertThat(punto.referencia()).isNull();
            assertThat(punto.completo()).isFalse();
            assertThat(evaluacion.puntosCompletos()).isEqualTo(5);
            assertThat(evaluacion.faltantes()).containsExactly(
                    "«Temperatura»: falta la lectura del patrón en 1 punto libre",
                    "«Temperatura»: falta elegir un patrón");
        }

        @Test
        @DisplayName("un punto libre leido contra un patron negativo calcula E = x̄ − p con el signo de cada uno")
        void patronNegativo() {
            // Una nevera: el patron marca -18,4 y el equipo -18,1; E = +0,3, dentro del EMP de 1.
            PointEvaluation punto = de(evaluarCon(3, "0.3", null, todos(en(libre, "-18.4", "-18.1"))), libre);

            assertThat(punto.referencia()).isEqualByComparingTo("-18.4");
            assertThat(punto.resultado().error()).isEqualByComparingTo("0.3");
            assertThat(punto.resultado().conforme()).isTrue();
        }

        @Test
        @DisplayName("una lectura del patron en cero es una referencia, no su ausencia")
        void patronEnCero() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos(en(libre, "0", "0.4")));

            assertThat(de(evaluacion, libre).completo()).isTrue();
            assertThat(de(evaluacion, libre).resultado().error()).isEqualByComparingTo("0.4");
            assertThat(evaluacion.faltantes()).isEmpty();
        }

        // ------------------------------------------------------------------ el patrón en cada toma (2026-12-15)

        private static final String OBSOLETO = "«Temperatura»: cambió la calibración del catálogo o la forma de tomar"
                + " sus lecturas; hay que volver a enviar el parámetro";

        /** Las lecturas «secuencia=valor», en el orden que se den: para dejar huecos o números de más. */
        private static List<PointReading> numeradas(String... pares) {
            List<PointReading> lecturas = new ArrayList<>();
            for (String par : pares) {
                String[] partes = par.split("=");
                lecturas.add(new PointReading(Integer.parseInt(partes[0]), d(partes[1])));
            }

            return lecturas;
        }

        private static PointRecord porToma(UUID punto, List<PointReading> patron, List<PointReading> equipo) {
            return new PointRecord(punto, null, equipo, patron);
        }

        private CalibrationEvaluation cerradoDeAntes(PointRecord... puntos) {
            return CalibrationEvaluator.evaluateClosedVersion3(plantilla(3), registro(CONDICIONES, new ParameterRecord(
                    idParametro, UnaPlantilla.UNIDAD, d("0.1"), List.of(patron(idPatron, "0.3")), List.of(puntos))),
                    HOY, null);
        }

        /** El mismo resultado sin la media del patrón, que es lo único que añade la toma. */
        private static GumCalculator.PointResult sinMediaPatron(GumCalculator.PointResult r) {
            return new GumCalculator.PointResult(r.media(), r.error(), r.desviacion(), r.lecturas(),
                    r.uRepetibilidad(), r.uPatron(), r.uResolucion(), r.uResolucionEnCero(), r.uCombinada(),
                    r.uExpandida(), r.conforme(), r.marcado());
        }

        @Test
        @DisplayName("en la repetibilidad el patron va en cada toma: p es su media sin redondear y E la media de las"
                + " diferencias, conforme en el borde exacto con medias que no terminan")
        void porTomaCompleto() {
            // p = 19,4; 19,5; 19,5 y x = 20,4; 20,6; 20,4: Σd = 3,0 = 3 · EMP; p̄ = 19,4666… y x̄ = 20,4666….
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos(porToma(repetido,
                    numeradas("1=19.4", "2=19.5", "3=19.5"), numeradas("1=20.4", "2=20.6", "3=20.4"))));

            PointEvaluation punto = de(evaluacion, repetido);
            assertThat(evaluacion.faltantes()).isEmpty();
            assertThat(punto.completo()).isTrue();
            assertThat(punto.lecturaPatron()).isNull();
            assertThat(punto.lecturasPatron()).extracting(PointReading::secuencia).containsExactly(1, 2, 3);
            assertThat(punto.referencia()).isEqualTo(punto.resultado().mediaPatron());
            assertThat(punto.referencia().toPlainString()).startsWith("19.4666666");
            assertThat(punto.resultado().error()).isEqualByComparingTo("1");
            assertThat(punto.resultado().conforme()).isTrue();
            assertThat(punto.impreso().mediaPatron()).isEqualByComparingTo("19.47");
        }

        @Test
        @DisplayName("pasado el borde por una centesima ya no es conforme")
        void porTomaPasadoElBorde() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos(porToma(repetido,
                    numeradas("1=19.4", "2=19.5", "3=19.5"), numeradas("1=20.4", "2=20.6", "3=20.41"))));

            assertThat(de(evaluacion, repetido).resultado().conforme()).isFalse();
            assertThat(evaluacion.hayNoConforme()).isTrue();
        }

        @Test
        @DisplayName("un patron constante en cada toma da lo mismo que la lectura unica de un cerrado de antes")
        void constanteComoAntes() {
            String[] lecturas = {"20.5", "20.5", "20.4"};
            PointEvaluation ahora = de(evaluarCon(3, "0.3", null, todos(tomas(repetido, "19.4", lecturas))),
                    repetido);
            PointEvaluation antes = de(cerradoDeAntes(todos(en(repetido, "19.4", lecturas))), repetido);

            assertThat(sinMediaPatron(ahora.resultado())).isEqualTo(antes.resultado());
            assertThat(ahora.impreso().media()).isEqualTo(antes.impreso().media());
            assertThat(ahora.impreso().error()).isEqualTo(antes.impreso().error());
            assertThat(ahora.impreso().desviacion()).isEqualTo(antes.impreso().desviacion());
            assertThat(ahora.impreso().uExpandida()).isEqualTo(antes.impreso().uExpandida());
            assertThat(ahora.referencia()).isEqualTo(antes.referencia());
        }

        @Test
        @DisplayName("un borrador con la lectura unica del patron en la repetibilidad es obsoleto y no se reparte entre"
                + " las tomas")
        void borradorConLaLecturaUnica() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null,
                    todos(en(repetido, "19.4", "20.4", "20.4", "20.4")));

            assertThat(evaluacion.parametros().getFirst().obsoleto()).isTrue();
            assertThat(evaluacion.obsoletos()).isEqualTo(1);
            assertThat(de(evaluacion, repetido).resultado()).isNull();
            assertThat(de(evaluacion, repetido).lecturasPatron()).isEmpty();
            assertThat(de(evaluacion, repetido).lecturaPatron()).isEqualByComparingTo("19.4");
            assertThat(evaluacion.faltantes()).containsExactly(OBSOLETO);
        }

        @Test
        @DisplayName("un cerrado en la version 3 con la lectura unica se recalcula como se firmo: no es obsoleto")
        void cerradoDeAntesSeLeeIgual() {
            CalibrationEvaluation evaluacion = cerradoDeAntes(todos());
            CalibrationEvaluation conLaUnica = cerradoDeAntes(todos(en(repetido, "19.4", "20.4", "20.4", "20.4")));

            assertThat(conLaUnica.parametros().getFirst().obsoleto()).isFalse();
            assertThat(conLaUnica.faltantes()).isEmpty();
            assertThat(de(conLaUnica, repetido).referencia()).isEqualByComparingTo("19.4");
            assertThat(de(conLaUnica, repetido).resultado().error()).isEqualByComparingTo("1.0");
            // Y lo que ya tenía tomas se lee con tomas también en un cerrado.
            assertThat(de(evaluacion, repetido).resultado().mediaPatron()).isEqualByComparingTo("19.4");
        }

        @Test
        @DisplayName("un cerrado en la version 3 con la lectura unica, leido por CalibrationSource como lo lee el informe,"
                + " tampoco es obsoleto")
        void cerradoDeAntesPorCalibrationSource() {
            // La prueba de arriba llama a evaluateClosedVersion3 directamente; esta comprueba que CalibrationSource, por
            // donde pasan el API y el informe, la usa para un cerrado sin resultados congelados.
            CalibrationRecord registro = registro(CONDICIONES, new ParameterRecord(idParametro, UnaPlantilla.UNIDAD,
                    d("0.1"), List.of(patron(idPatron, "0.3")),
                    List.of(todos(en(repetido, "19.4", "20.4", "20.4", "20.4")))));
            ReportDocument base = UnDocumento.CUALQUIERA;
            ReportDocument documento = new ReportDocument(base.version(), base.orden(), base.cliente(), base.equipo(),
                    base.verificaciones(), base.empresa(), base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(),
                    base.patrones(), plantilla(3), null);
            ServiceReport reporte = ServiceReport.rehydrate(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    ReportState.FINALIZADO, null, null, "Calibrado", null, null, null, List.of(), null, null, List.of(),
                    null, null, HOY.atTime(9, 0), List.of(), List.of(), true, documento, false, null, null, registro);

            CalibrationEvaluation leida = CalibrationSource.of(reporte, () -> {
                throw new AssertionError("Un cerrado no consulta la plantilla de hoy");
            }, p -> Map.of(), HOY).evaluacion();

            assertThat(leida.parametros().getFirst().obsoleto()).isFalse();
            assertThat(leida.faltantes()).isEmpty();
            assertThat(de(leida, repetido).referencia()).isEqualByComparingTo("19.4");
            assertThat(de(leida, repetido).resultado().error()).isEqualByComparingTo("1.0");
        }

        @Test
        @DisplayName("una toma con solo el patron: le faltan las lecturas del equipo, no las del patron")
        void tomaConSoloElPatron() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos(porToma(repetido,
                    numeradas("1=19.4", "2=19.5", "3=19.5"), numeradas("1=20.4", "2=20.6"))));

            PointEvaluation punto = de(evaluacion, repetido);
            assertThat(punto.completo()).isFalse();
            assertThat(punto.resultado()).isNull();
            assertThat(punto.referencia()).isNotNull();
            assertThat(evaluacion.faltantes()).containsExactly("«Temperatura»: faltan lecturas en 1 de 6 puntos");
        }

        @Test
        @DisplayName("una toma con solo el equipo: falta la lectura del patron en el punto libre, y no hay referencia")
        void tomaConSoloElEquipo() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos(porToma(repetido,
                    numeradas("1=19.4", "2=19.5"), numeradas("1=20.4", "2=20.6", "3=20.4"))));

            PointEvaluation punto = de(evaluacion, repetido);
            assertThat(punto.completo()).isFalse();
            assertThat(punto.referencia()).isNull();
            assertThat(evaluacion.puntosCompletos()).isEqualTo(5);
            assertThat(evaluacion.faltantes())
                    .containsExactly("«Temperatura»: falta la lectura del patrón en 1 punto libre");
        }

        @Test
        @DisplayName("un hueco en medio de las tomas del patron deja el punto incompleto aunque esten las del equipo")
        void hueco() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos(porToma(repetido,
                    numeradas("1=19.4", "3=19.5"), numeradas("1=20.4", "2=20.6", "3=20.4"))));

            assertThat(de(evaluacion, repetido).completo()).isFalse();
            assertThat(evaluacion.faltantes())
                    .containsExactly("«Temperatura»: falta la lectura del patrón en 1 punto libre");
        }

        @Test
        @DisplayName("solo las tomas del patron, sin ninguna del equipo, se guardan y se ensenan")
        void soloLasDelPatron() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos(porToma(repetido,
                    numeradas("1=19.4", "2=19.5", "3=19.5"), List.of())));

            assertThat(de(evaluacion, repetido).lecturasPatron()).hasSize(3);
            assertThat(de(evaluacion, repetido).lecturas()).isEmpty();
            assertThat(evaluacion.faltantes()).containsExactly("«Temperatura»: faltan lecturas en 1 de 6 puntos");
        }

        @Test
        @DisplayName("lecturas del patron por toma en un punto de exactitud, con nominal o en una posicion: obsoleto")
        void porTomaDondeNoCabe() {
            for (UUID donde : List.of(libre, nominal, centro)) {
                CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null,
                        todos(porToma(donde, numeradas("1=19.4"), numeradas("1=19.6"))));

                assertThat(evaluacion.parametros().getFirst().obsoleto()).as("en %s", donde).isTrue();
                assertThat(evaluacion.faltantes()).as("en %s", donde).containsExactly(OBSOLETO);
            }
        }

        @Test
        @DisplayName("una toma del patron mas alla de las repeticiones —la calibracion bajo de diez a tres— es obsoleta")
        void tomaDeMas() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", null, todos(porToma(repetido,
                    numeradas("1=19.4", "2=19.5", "3=19.5", "4=19.5"), numeradas("1=20.4", "2=20.6", "3=20.4"))));

            assertThat(evaluacion.parametros().getFirst().obsoleto()).isTrue();
            assertThat(evaluacion.faltantes()).containsExactly(OBSOLETO);
        }

        @Test
        @DisplayName("fuera de servicio exime de las tomas del patron, como de las del equipo")
        void porTomaFueraDeServicio() {
            CalibrationEvaluation evaluacion = evaluarCon(3, "0.3", ServiceResult.FUERA_DE_SERVICIO,
                    todos(porToma(repetido, numeradas("1=19.4"), List.of())));

            assertThat(evaluacion.faltantes()).isEmpty();
        }

        @Test
        @DisplayName("una nevera por toma: el patron negativo resta con su signo en cada toma")
        void porTomaNegativo() {
            PointEvaluation punto = de(evaluarCon(3, "0.3", null, todos(porToma(repetido,
                    numeradas("1=-18.4", "2=-18.5", "3=-18.3"), numeradas("1=-18.1", "2=-18.1", "3=-18.0")))),
                    repetido);

            assertThat(punto.referencia()).isEqualByComparingTo("-18.4");
            assertThat(punto.resultado().error().doubleValue())
                    .isCloseTo(1.0 / 3, org.assertj.core.data.Offset.offset(1e-15));
            assertThat(punto.resultado().conforme()).isTrue();
        }
    }
}

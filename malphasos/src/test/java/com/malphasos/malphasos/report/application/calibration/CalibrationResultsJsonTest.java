package com.malphasos.malphasos.report.application.calibration;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import com.malphasos.malphasos.report.UnDocumento;
import com.malphasos.malphasos.report.application.model.CalibrationView;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSource;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluator;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import com.malphasos.malphasos.report.infrastructure.input.model.response.CalibrationResponse;
import com.malphasos.malphasos.report.infrastructure.output.entities.ServiceReportEntity;
import com.malphasos.malphasos.report.infrastructure.output.mapper.ServiceReportPersistenceMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lo que congela el cierre de una calibración (versión 4, 2026-12-11), pasado por el JSON de verdad —el del mapper de
 * persistencia, {@code t_documento}— y leído otra vez: la respuesta del API de un cerrado tiene que decir exactamente
 * lo que decía el cálculo del día del cierre, y lo impreso, el mismo texto carácter a carácter.
 *
 * <p>{@code CalibrationResultsTest} prueba la ida y vuelta en memoria; aquí entra el JSON, que es donde un
 * {@code BigDecimal} con escala negativa —{@code 0E+19}, una {@code u} de repetibilidad con s = 0— o un texto con ceros
 * a la derecha podría cambiar sin que nadie lo viera.
 */
class CalibrationResultsJsonTest {

    private static final LocalDate CIERRE = LocalDate.of(2026, 6, 1);
    private static final LocalDate HOY = LocalDate.of(2026, 12, 11);
    private static final AmbientConditions CONDICIONES = new AmbientConditions(
            new BigDecimal("20"), new BigDecimal("20.5"), new BigDecimal("55"), new BigDecimal("56"), null);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ServiceReportPersistenceMapper mapper = new ServiceReportPersistenceMapper();

    private static BigDecimal d(String valor) {
        return new BigDecimal(valor);
    }

    private static CalibrationStandardCopy patron(String incertidumbre, LocalDate vencimiento, UUID unidad) {
        return new CalibrationStandardCopy(UUID.randomUUID(), unidad, false, CIERRE, "Patron", null, "S-1", "CAL-1",
                vencimiento, null, null, null, null, null, null, d(incertidumbre), d("2"));
    }

    private static CalibrationStandardCopy patron(String incertidumbre) {
        return patron(incertidumbre, LocalDate.of(2027, 1, 1), UnaPlantilla.UNIDAD);
    }

    private static PointRecord punto(CalibrationTemplate de, CalibrationShape forma, int posicion, BigDecimal patron,
            String... valores) {
        List<PointReading> lecturas = new ArrayList<>();
        for (int i = 0; i < valores.length; i++) {
            lecturas.add(new PointReading(i + 1, d(valores[i])));
        }

        return new PointRecord(UnaPlantilla.punto(de, 0, forma, posicion).id(), patron, lecturas);
    }

    private static ReportDocument documento(CalibrationSnapshot calibracion) {
        ReportDocument base = UnDocumento.CUALQUIERA;

        return new ReportDocument(ReportDocument.VERSION, base.orden(), base.cliente(), base.equipo(),
                base.verificaciones(), base.empresa(), base.ingeniero(), base.huellaFirmaIngeniero(), base.pasos(),
                base.patrones(), calibracion);
    }

    private static ServiceReport cerrado(UUID id, ReportDocument documento, CalibrationRecord registro,
            ServiceResult resultado) {
        return ServiceReport.rehydrate(id, UUID.randomUUID(), UUID.randomUUID(), ReportState.FINALIZADO, null, null,
                "Calibrado", null, null, null, List.of(), null, null, List.of(), null, resultado, CIERRE.atTime(9, 0),
                List.of(), List.of(), true, documento, false, null, null, registro);
    }

    /** Una plantilla de presión con la U a dos cifras en las decenas: la media y el error se imprimen a decenas. */
    private static CalibrationTemplate grande() {
        return UnaPlantilla.armar("Metodo", new ParameterDraft(null, "Presion", UnaPlantilla.UNIDAD, false, List.of(
                new TestDraft(CalibrationShape.EXACTITUD, null, null,
                        List.of(new PointDraft(d("1200"), null, d("200"), false))),
                new TestDraft(CalibrationShape.REPETIBILIDAD, 3, null,
                        List.of(new PointDraft(d("1200"), null, d("200"), false))))));
    }

    /** Lo que responde el API: del cálculo del día del cierre, o de lo congelado tras pasar por la base. */
    private record DosRespuestas(CalibrationResponse calculada, CalibrationResponse leida, String json) {
    }

    private DosRespuestas cerrarGuardarYLeer(CalibrationSnapshot foto, CalibrationRecord registro,
            ServiceResult resultado) {
        UUID id = UUID.randomUUID();
        // Se congela lo medido como vuelve de la base, que es lo que congela el servicio: cierra el reporte que acaba
        // de leer. El mapeador ordena los patrones por identificador al escribir, así que congelarlo en el orden en que
        // se midió dejaba lo que falta en otro orden que el de la lectura, según cómo cayeran los identificadores
        // aleatorios de los patrones: la prueba fallaba una de cada dos veces.
        CalibrationRecord medido = mapper.toDomain(mapper.toEntity(cerrado(id, null, registro, resultado), null))
                .getCalibracion();
        ReportDocument congelado = UnDocumento.congeladoAlCerrar(documento(foto),
                cerrado(id, null, medido, resultado), CIERRE);
        ServiceReportEntity guardado = mapper.toEntity(cerrado(id, congelado, medido, resultado), null);
        ServiceReport leido = mapper.toDomain(guardado);

        CalibrationSource.Outcome calibracion = CalibrationSource.of(leido, () -> {
            throw new AssertionError("Un reporte cerrado no consulta la plantilla de hoy");
        }, plantilla -> {
            throw new AssertionError("Un reporte cerrado no sugiere resoluciones");
        }, HOY);
        // Lo medido como vuelve de la base, con los patrones en el orden en que el mapeador los escribe —por
        // identificador—: lo que leería el borrador.
        CalibrationEvaluation delCierre = CalibrationEvaluator.evaluate(foto,
                leido.getCalibracion() == null ? CalibrationRecord.empty() : leido.getCalibracion(), Map.of(), CIERRE,
                resultado);

        return new DosRespuestas(respuesta(id, foto, delCierre),
                respuesta(id, calibracion.plantilla(), calibracion.evaluacion()), guardado.getDocumento());
    }

    private static CalibrationResponse respuesta(UUID id, CalibrationSnapshot foto, CalibrationEvaluation evaluacion) {
        return CalibrationResponse.from(new CalibrationView(id, ReportState.FINALIZADO, true, foto.metodo(),
                foto.reglaDecision(), foto.calculo(), evaluacion));
    }

    /** Todo lo que el API escribe, con los números comparados por valor y los textos impresos carácter a carácter. */
    private static void dicenLoMismo(DosRespuestas respuestas) {
        assertThat(respuestas.leida()).usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(respuestas.calculada());
        assertThat(impresos(respuestas.leida())).isEqualTo(impresos(respuestas.calculada()));
        // El impreso, también como lo escribe el API en JSON: es el texto que la pantalla pinta.
        assertThat(JSON.writeValueAsString(impresos(respuestas.leida())))
                .isEqualTo(JSON.writeValueAsString(impresos(respuestas.calculada())));
    }

    private static List<CalibrationResponse.Printed> impresos(CalibrationResponse respuesta) {
        return respuesta.parametros().stream()
                .flatMap(p -> p.pruebas().stream())
                .flatMap(t -> t.puntos().stream())
                .map(p -> p.resultado() == null ? null : p.resultado().impreso())
                .toList();
    }

    @Test
    @DisplayName("una repetibilidad con s = 0: el cero con escala negativa se congela como 0 y lo impreso no cambia")
    void desviacionCero() {
        CalibrationTemplate plantilla = UnaPlantilla.completa();
        CalibrationSnapshot foto = UnaFotografia.de(plantilla);
        CalibrationRecord registro = new CalibrationRecord(CONDICIONES, List.of(new ParameterRecord(
                plantilla.getParametros().getFirst().id(), UnaPlantilla.UNIDAD, d("0.1"), List.of(patron("0.3")),
                List.of(punto(plantilla, CalibrationShape.EXACTITUD, 0, null, "19.975"),
                        punto(plantilla, CalibrationShape.EXACTITUD, 1, null, "37.0"),
                        punto(plantilla, CalibrationShape.POSICIONES, 0, null, "100.0"),
                        punto(plantilla, CalibrationShape.POSICIONES, 1, null, "99.9"),
                        punto(plantilla, CalibrationShape.REPETIBILIDAD, 0, null, "37.0", "37.0", "37.0")))));

        DosRespuestas respuestas = cerrarGuardarYLeer(foto, registro, ServiceResult.OPERATIVO);

        CalibrationResponse.Result repetibilidad = respuestas.calculada().parametros().getFirst().pruebas().get(2)
                .puntos().getFirst().resultado();
        // El caso existe: el cálculo da una u de repetibilidad cero con escala negativa.
        assertThat(repetibilidad.uRepetibilidad().signum()).isZero();
        assertThat(repetibilidad.uRepetibilidad().scale()).isNegative();
        String congelados = JSON.readTree(respuestas.json()).get("resultadosCalibracion").toString();
        assertThat(congelados).contains("\"uRepetibilidad\":\"0\"").doesNotContain("E+").doesNotContain("E-");
        dicenLoMismo(respuestas);
        assertThat(impresos(respuestas.leida())).extracting(p -> p.media() + " " + p.error() + " " + p.desviacion()
                + " " + p.uExpandida()).containsExactly(
                        // −0,025 a centésimas, con la mitad alejándose del cero.
                        "19.98 -0.03 null 0.31",
                        "37.00 0.00 null 0.31",
                        "100.00 0.00 null 0.31",
                        "99.90 -0.10 null 0.31",
                        // s = 0 con los decimales de U.
                        "37.00 0.00 0.00 0.31");
    }

    @Test
    @DisplayName("una U en las decenas: media, error y s a decenas sin exponente, iguales tras la base")
    void uEnLasDecenas() {
        CalibrationTemplate plantilla = grande();
        CalibrationSnapshot foto = UnaFotografia.de(plantilla);
        CalibrationRecord registro = new CalibrationRecord(CONDICIONES, List.of(new ParameterRecord(
                plantilla.getParametros().getFirst().id(), UnaPlantilla.UNIDAD, d("1"), List.of(patron("130")),
                List.of(punto(plantilla, CalibrationShape.EXACTITUD, 0, null, "1234.5"),
                        punto(plantilla, CalibrationShape.REPETIBILIDAD, 0, null, "1210", "1210", "1210")))));

        DosRespuestas respuestas = cerrarGuardarYLeer(foto, registro, ServiceResult.OPERATIVO);

        dicenLoMismo(respuestas);
        // U = 2·√(65² + (1/√12)²) = 130,0013 → 140 hacia arriba; x̄ y E a decenas; s = 0 sin decimales.
        assertThat(impresos(respuestas.leida())).extracting(p -> p.media() + " " + p.error() + " " + p.desviacion()
                + " " + p.uExpandida()).containsExactly("1230 30 null 140", "1210 10 0 140");
    }

    @Test
    @DisplayName("puntos libres (V71): la lectura del patrón y la referencia vuelven iguales")
    void puntosLibres() {
        CalibrationTemplate plantilla = UnaPlantilla.conPuntosLibres();
        CalibrationSnapshot foto = UnaFotografia.de(plantilla);
        CalibrationRecord registro = new CalibrationRecord(CONDICIONES, List.of(new ParameterRecord(
                plantilla.getParametros().getFirst().id(), UnaPlantilla.UNIDAD, d("0.1"), List.of(patron("0.3")),
                List.of(punto(plantilla, CalibrationShape.EXACTITUD, 0, d("-4.20"), "-4.6"),
                        punto(plantilla, CalibrationShape.EXACTITUD, 1, null, "37.1"),
                        tomas(plantilla, List.of("19.4", "19.5", "19.4"), "20.4", "20.5", "20.4")))));

        DosRespuestas respuestas = cerrarGuardarYLeer(foto, registro, ServiceResult.OPERATIVO);

        dicenLoMismo(respuestas);
        CalibrationResponse.Point libre = respuestas.leida().parametros().getFirst().pruebas().getFirst().puntos()
                .getFirst();
        assertThat(libre.valor()).isNull();
        assertThat(libre.lecturaPatron()).isEqualByComparingTo("-4.2");
        assertThat(libre.referencia()).isEqualByComparingTo("-4.2");
        assertThat(libre.resultado().impreso().error()).isEqualTo("-0.40");
    }

    /** El punto de repetibilidad con el patrón leído en cada toma (2026-12-15). */
    private static PointRecord tomas(CalibrationTemplate de, List<String> patron, String... valores) {
        List<PointReading> lecturas = new ArrayList<>();
        List<PointReading> patrones = new ArrayList<>();
        for (int i = 0; i < valores.length; i++) {
            lecturas.add(new PointReading(i + 1, d(valores[i])));
            patrones.add(new PointReading(i + 1, d(patron.get(i))));
        }

        return new PointRecord(UnaPlantilla.punto(de, 0, CalibrationShape.REPETIBILIDAD, 0).id(), null, lecturas,
                patrones);
    }

    @Test
    @DisplayName("el patrón en cada toma: sus lecturas, su media sin redondear y la impresa vuelven iguales de lo"
            + " congelado")
    void patronEnCadaToma() {
        CalibrationTemplate plantilla = UnaPlantilla.conPuntosLibres();
        CalibrationSnapshot foto = UnaFotografia.de(plantilla);
        // p̄ = 58,3/3 = 19,4333…, que no termina: el texto congelado tiene que volver con todas sus cifras.
        CalibrationRecord registro = new CalibrationRecord(CONDICIONES, List.of(new ParameterRecord(
                plantilla.getParametros().getFirst().id(), UnaPlantilla.UNIDAD, d("0.1"), List.of(patron("0.3")),
                List.of(punto(plantilla, CalibrationShape.EXACTITUD, 0, d("-4.20"), "-4.6"),
                        punto(plantilla, CalibrationShape.EXACTITUD, 1, null, "37.1"),
                        tomas(plantilla, List.of("19.4", "19.5", "19.4"), "20.4", "20.5", "20.4")))));

        DosRespuestas respuestas = cerrarGuardarYLeer(foto, registro, ServiceResult.OPERATIVO);

        dicenLoMismo(respuestas);
        CalibrationResponse.Point r1 = respuestas.leida().parametros().getFirst().pruebas().get(1).puntos()
                .getFirst();
        assertThat(r1.lecturaPatron()).isNull();
        assertThat(r1.lecturasPatron()).extracting(CalibrationResponse.Reading::secuencia).containsExactly(1, 2, 3);
        assertThat(r1.referencia().toPlainString()).isEqualTo("19.433333333333333333");
        assertThat(r1.resultado().impreso().mediaPatron()).isEqualTo("19.43");
        assertThat(r1.resultado().impreso().media()).isEqualTo("20.43");
        assertThat(r1.resultado().impreso().error()).isEqualTo("1.00");
        JsonNode congelado = JSON.readTree(respuestas.json())
                .at("/resultadosCalibracion/parametros/0/pruebas/1/puntos/0/resultado");
        assertThat(congelado.at("/mediaPatron").asString()).isEqualTo("19.433333333333333333");
        assertThat(congelado.at("/impreso/mediaPatron").asString()).isEqualTo("19.43");
        // Los demás puntos no la tienen.
        CalibrationResponse.Point x1 = respuestas.leida().parametros().getFirst().pruebas().getFirst().puntos()
                .getFirst();
        assertThat(x1.lecturasPatron()).isEmpty();
        assertThat(x1.resultado().impreso().mediaPatron()).isNull();
    }

    @Test
    @DisplayName("un t_documento congelado antes del patrón en cada toma, sin la clave mediaPatron, se lee igual: lo"
            + " mismo que dice con ella en nulo")
    void documentoDeAntes() {
        CalibrationTemplate plantilla = UnaPlantilla.completa();
        CalibrationSnapshot foto = UnaFotografia.de(plantilla);
        CalibrationRecord registro = new CalibrationRecord(CONDICIONES, List.of(new ParameterRecord(
                plantilla.getParametros().getFirst().id(), UnaPlantilla.UNIDAD, d("0.1"), List.of(patron("0.3")),
                List.of(punto(plantilla, CalibrationShape.EXACTITUD, 0, null, "20.1"),
                        punto(plantilla, CalibrationShape.EXACTITUD, 1, null, "37.2"),
                        punto(plantilla, CalibrationShape.POSICIONES, 0, null, "100.1"),
                        punto(plantilla, CalibrationShape.POSICIONES, 1, null, "100.0"),
                        punto(plantilla, CalibrationShape.REPETIBILIDAD, 0, null, "37.0", "37.1", "37.2")))));
        UUID id = UUID.randomUUID();
        ReportDocument congelado = UnDocumento.congeladoAlCerrar(documento(foto),
                cerrado(id, null, registro, ServiceResult.OPERATIVO), CIERRE);
        ServiceReportEntity actual = mapper.toEntity(cerrado(id, congelado, registro, ServiceResult.OPERATIVO), null);
        // El mismo documento como lo escribía el cierre antes: sin las dos claves nuevas.
        String deAntes = actual.getDocumento().replace("\"mediaPatron\":null,", "");
        assertThat(deAntes).isNotEqualTo(actual.getDocumento()).doesNotContain("mediaPatron");
        ServiceReportEntity viejo = mapper.toEntity(cerrado(id, congelado, registro, ServiceResult.OPERATIVO), null);
        viejo.setDocumento(deAntes);

        CalibrationSource.Outcome hoy = CalibrationSource.of(mapper.toDomain(actual), () -> null, p -> Map.of(), HOY);
        CalibrationSource.Outcome antes = CalibrationSource.of(mapper.toDomain(viejo), () -> null, p -> Map.of(), HOY);

        assertThat(mapper.toDomain(viejo).getDocumento()).isEqualTo(mapper.toDomain(actual).getDocumento());
        assertThat(respuesta(id, antes.plantilla(), antes.evaluacion())).usingRecursiveComparison()
                .isEqualTo(respuesta(id, hoy.plantilla(), hoy.evaluacion()));
    }

    @Test
    @DisplayName("fuera de servicio sin sección, como lo encontraría el congelado tardío: nada calculado, lo que"
            + " faltaba congelado, y el cerrado se sigue leyendo")
    void fueraDeServicioSinSeccion() {
        CalibrationTemplate plantilla = UnaPlantilla.completa();
        CalibrationSnapshot foto = UnaFotografia.de(plantilla);

        DosRespuestas respuestas = cerrarGuardarYLeer(foto, null, ServiceResult.FUERA_DE_SERVICIO);

        dicenLoMismo(respuestas);
        // El servicio no cierra así una calibración (le faltan las condiciones y el patrón); lo que faltaba se congela
        // como estaba y se vuelve a leer igual.
        assertThat(respuestas.leida().faltantes()).isNotEmpty();
        assertThat(respuestas.leida().avance().puntosCompletos()).isZero();
        assertThat(impresos(respuestas.leida())).containsOnlyNulls().hasSize(5);
    }

    @Test
    @DisplayName("un parámetro obsoleto, un huérfano, un patrón vencido y otro en otra unidad: igual tras la base")
    void loQueNoSeCalcula() {
        CalibrationTemplate plantilla = UnaPlantilla.dosParametros();
        CalibrationSnapshot foto = UnaFotografia.de(plantilla);
        UUID temperatura = plantilla.getParametros().get(0).id();
        UUID humedad = plantilla.getParametros().get(1).id();
        CalibrationRecord registro = new CalibrationRecord(CONDICIONES, List.of(
                // Registrado en otra unidad: obsoleto.
                new ParameterRecord(temperatura, UUID.randomUUID(), d("0.1"), List.of(patron("0.3")), List.of()),
                new ParameterRecord(humedad, UnaPlantilla.UNIDAD, d("0.1"), List.of(
                        patron("0.3", LocalDate.of(2026, 5, 1), UnaPlantilla.UNIDAD),
                        patron("0.9", LocalDate.of(2027, 1, 1), UUID.randomUUID())), List.of(
                        new PointRecord(UnaPlantilla.punto(plantilla, 1, CalibrationShape.EXACTITUD, 0).id(), null,
                                List.of(new PointReading(1, d("20.1")))))),
                new ParameterRecord(UUID.randomUUID(), UnaPlantilla.UNIDAD, d("0.1"), List.of(), List.of())));

        DosRespuestas respuestas = cerrarGuardarYLeer(foto, registro, ServiceResult.FUERA_DE_SERVICIO);

        dicenLoMismo(respuestas);
        CalibrationResponse leida = respuestas.leida();
        assertThat(leida.obsoletos()).isEqualTo(1);
        assertThat(leida.huerfanos()).isEqualTo(1);
        assertThat(leida.parametros().get(0).obsoleto()).isTrue();
        assertThat(leida.parametros().get(1).patrones()).extracting(CalibrationResponse.Standard::vigente)
                .containsExactlyInAnyOrder(false, true);
        assertThat(leida.parametros().get(1).patrones()).extracting(CalibrationResponse.Standard::otraUnidad)
                .containsExactlyInAnyOrder(false, true);
    }

    @Test
    @DisplayName("guardar otra vez un cerrado ya leído deja el mismo t_documento, con los textos de los ceros intactos")
    void guardarDosVeces() {
        CalibrationTemplate plantilla = UnaPlantilla.completa();
        CalibrationSnapshot foto = UnaFotografia.de(plantilla);
        CalibrationRecord registro = new CalibrationRecord(CONDICIONES, List.of(new ParameterRecord(
                plantilla.getParametros().getFirst().id(), UnaPlantilla.UNIDAD, d("0.1"), List.of(patron("0.3")),
                List.of(punto(plantilla, CalibrationShape.REPETIBILIDAD, 0, null, "37.0", "37.0", "37.0")))));
        UUID id = UUID.randomUUID();
        ReportDocument congelado = UnDocumento.congeladoAlCerrar(documento(foto),
                cerrado(id, null, registro, ServiceResult.FUERA_DE_SERVICIO), CIERRE);
        ServiceReportEntity primera = mapper.toEntity(cerrado(id, congelado, registro, ServiceResult.FUERA_DE_SERVICIO),
                null);

        ServiceReportEntity segunda = mapper.toEntity(mapper.toDomain(primera), null);

        JsonNode antes = JSON.readTree(primera.getDocumento());
        assertThat(JSON.readTree(segunda.getDocumento())).isEqualTo(antes);
        JsonNode resultado = antes.at("/resultadosCalibracion/parametros/0/pruebas/2/puntos/0/resultado");
        assertThat(resultado.at("/impreso/desviacion").isString()).isTrue();
        assertThat(resultado.at("/impreso/desviacion").asString()).isEqualTo("0.00");
        assertThat(resultado.at("/uRepetibilidad").asString()).isEqualTo("0");
    }
}

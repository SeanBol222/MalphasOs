package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.ParameterEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.PointEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.StandardEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.TestEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator.PointResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator.PrintedPoint;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Lo que una calibración calculó el día que se cerró, congelado en el documento del informe (versión 4,
 * 2026-12-11).
 *
 * <p><b>Decidido por el usuario: «congelar al cerrar».</b> Un informe de calibración cerrado no vuelve a calcular
 * sus resultados: el cálculo va a cambiar —la resolución del propio patrón, la uniformidad del medio, las pesas
 * apiladas—, y un cambio de {@link GumCalculator} o de {@link CalibrationEvaluator} no puede cambiar un informe ya
 * firmado. Corrige la regla del lote 2, «nada calculado se guarda», a «nada calculado se guarda <b>mientras el
 * reporte es borrador</b>». Es la misma decisión que con la plantilla (versión 3), la tolerancia de una verificación
 * o la ficha de un patrón, llevada a lo que de ellos se calcula.
 *
 * <p><b>Lleva solo lo calculado.</b> Lo medido —condiciones, resolución, lecturas, patrones copiados— sigue en el
 * contenido del reporte, que ya no cambia al cerrar, y la plantilla en {@code calibracion}: los tres juntos componen
 * la misma {@link CalibrationEvaluation} que la vista y el informe leen, con {@link #evaluation}, sin llamar al
 * cálculo.
 *
 * <p><b>Los números van como texto</b>, el {@code toPlainString()} de cada uno: un número JSON pierde los ceros de la
 * derecha —0,10 llega como 0.1— y el informe imprimiría otra cifra que la que se calculó. Los cuatro impresos son
 * exactamente los de {@code CalibrationResponse.Printed}.
 *
 * @param faltantes lo que faltaba para cerrar el día del cierre; vacía en todo informe cerrado por el servicio, que
 *     no cierra una calibración a medias
 */
public record CalibrationResults(
        int puntosTotales,
        int puntosCompletos,
        int obsoletos,
        int huerfanos,
        boolean hayNoConforme,
        List<String> faltantes,
        List<Parametro> parametros) {

    public CalibrationResults {
        faltantes = faltantes == null ? List.of() : List.copyOf(faltantes);
        parametros = parametros == null ? List.of() : List.copyOf(parametros);
    }

    /** Congela lo calculado de una lectura: lo que el cierre guarda. */
    public static CalibrationResults of(CalibrationEvaluation evaluacion) {
        return new CalibrationResults(evaluacion.puntosTotales(), evaluacion.puntosCompletos(), evaluacion.obsoletos(),
                evaluacion.huerfanos(), evaluacion.hayNoConforme(), evaluacion.faltantes(),
                evaluacion.parametros().stream().map(CalibrationResults::parametro).toList());
    }

    /**
     * La lectura de la calibración cerrada, compuesta con lo congelado y sin calcular nada: la plantilla que congeló
     * el cierre da la forma, el registro del reporte lo medido, y estos resultados lo calculado. La sugerencia de la
     * resolución anterior es nula, como en todo reporte cerrado.
     *
     * @throws IllegalStateException si la plantilla tiene un parámetro, una prueba o un punto que los resultados no
     *     traen: el documento no es el que el cierre escribió, y calcular para tapar el hueco diría en un informe
     *     firmado algo que nadie firmó
     */
    public CalibrationEvaluation evaluation(CalibrationSnapshot plantilla, CalibrationRecord registro) {
        Objects.requireNonNull(plantilla, "Los resultados congelados se leen con la plantilla que congeló el cierre");
        CalibrationRecord medido = registro == null ? CalibrationRecord.empty() : registro;

        List<ParameterEvaluation> leidos = new ArrayList<>();
        for (CalibrationSnapshot.Parameter parametro : plantilla.parametros()) {
            Parametro congelado = parametro(parametro.id()).orElseThrow(() -> incompleto("el parámetro", parametro.id()));
            Optional<ParameterRecord> guardado = medido.parametro(parametro.id());

            List<StandardEvaluation> patrones = guardado.map(ParameterRecord::patrones).orElse(List.of()).stream()
                    .map(copia -> {
                        Patron suyo = congelado.patron(copia.id())
                                .orElseThrow(() -> incompleto("el patrón", copia.id()));
                        return new StandardEvaluation(copia, numero(suyo.uTipica()), suyo.vigente(), suyo.otraUnidad());
                    })
                    .toList();

            List<TestEvaluation> pruebas = new ArrayList<>();
            for (CalibrationSnapshot.Test prueba : parametro.pruebas()) {
                Prueba suya = congelado.prueba(prueba.id()).orElseThrow(() -> incompleto("la prueba", prueba.id()));
                List<PointEvaluation> puntos = new ArrayList<>();
                for (CalibrationSnapshot.Point punto : prueba.puntos()) {
                    Punto calculado = suya.punto(punto.id()).orElseThrow(() -> incompleto("el punto", punto.id()));
                    Optional<PointRecord> registrado = guardado.flatMap(g -> g.punto(punto.id()));
                    puntos.add(new PointEvaluation(punto.id(), punto.orden(), punto.valor(), punto.posicion(),
                            punto.emp(), punto.empInterpolado(),
                            registrado.map(PointRecord::lecturaPatron).orElse(null), numero(calculado.referencia()),
                            registrado.map(PointRecord::lecturas).orElse(List.of()),
                            registrado.map(PointRecord::lecturasPatron).orElse(List.of()), calculado.completo(),
                            calculado.resultado() == null ? null : calculado.resultado().calculado(),
                            calculado.resultado() == null ? null : calculado.resultado().impreso()
                                    .comoSeImprime(calculado.resultado())));
                }
                pruebas.add(new TestEvaluation(prueba.id(), prueba.forma(), prueba.repeticiones(), prueba.carga(),
                        puntos));
            }

            leidos.add(new ParameterEvaluation(parametro.id(), parametro.nombre(), parametro.idUnidad(),
                    parametro.unidad(), parametro.resolucionEnCero(), guardado.map(ParameterRecord::resolucion)
                            .orElse(null), null, congelado.obsoleto(), patrones, pruebas, congelado.idPatron()));
        }

        return new CalibrationEvaluation(medido.condiciones(), leidos, puntosTotales, puntosCompletos, obsoletos,
                huerfanos, faltantes, hayNoConforme);
    }

    /** Un parámetro por su identificador. Vacío si no está. */
    public Optional<Parametro> parametro(UUID id) {
        return parametros.stream().filter(p -> p.id().equals(id)).findFirst();
    }

    /**
     * Lo calculado de un parámetro.
     *
     * @param idPatron el patrón que decidió la incertidumbre de todos sus puntos, el de mayor {@code U/k} (D3); nulo
     *     si no tenía ninguno en su unidad
     * @param patrones lo calculado de cada patrón copiado: su incertidumbre típica, si valía el día del cierre y si se
     *     copió en otra unidad
     */
    public record Parametro(UUID id, boolean obsoleto, UUID idPatron, List<Patron> patrones, List<Prueba> pruebas) {

        public Parametro {
            Objects.requireNonNull(id, "Lo calculado de un parámetro lleva su identificador");
            patrones = patrones == null ? List.of() : List.copyOf(patrones);
            pruebas = pruebas == null ? List.of() : List.copyOf(pruebas);
        }

        public Optional<Patron> patron(UUID id) {
            return patrones.stream().filter(p -> p.id().equals(id)).findFirst();
        }

        public Optional<Prueba> prueba(UUID id) {
            return pruebas.stream().filter(p -> p.id().equals(id)).findFirst();
        }
    }

    /** Un patrón copiado, con su {@code U/k} y si su certificado valía el día del cierre. */
    public record Patron(UUID id, String uTipica, boolean vigente, boolean otraUnidad) {
    }

    public record Prueba(UUID id, List<Punto> puntos) {

        public Prueba {
            puntos = puntos == null ? List.of() : List.copyOf(puntos);
        }

        public Optional<Punto> punto(UUID id) {
            return puntos.stream().filter(p -> p.id().equals(id)).findFirst();
        }
    }

    /**
     * Un punto.
     *
     * @param referencia {@code p}, contra lo que se calculó el error: el nominal, la carga o la lectura del patrón;
     *     nula en un punto libre sin esa lectura
     * @param resultado nulo si el punto no se pudo calcular: le faltaban lecturas, la resolución o un patrón
     */
    public record Punto(UUID id, String referencia, boolean completo, Resultado resultado) {
    }

    /**
     * El resultado de un punto sin redondear, como lo dio {@link GumCalculator#point}, y lo que el informe imprime.
     *
     * @param mediaPatron la media de lo que marcó el patrón en cada toma (2026-12-15); nula donde no se lee por toma y
     *     en todo documento congelado antes, que no trae la clave
     * @param desviacion nula con una sola lectura
     */
    public record Resultado(
            String media,
            String mediaPatron,
            String error,
            String desviacion,
            int lecturas,
            String uRepetibilidad,
            String uPatron,
            String uResolucion,
            String uResolucionEnCero,
            String uCombinada,
            String uExpandida,
            boolean conforme,
            boolean marcado,
            Impreso impreso) {

        /** Sin patrón por toma. */
        public Resultado(
                String media,
                String error,
                String desviacion,
                int lecturas,
                String uRepetibilidad,
                String uPatron,
                String uResolucion,
                String uResolucionEnCero,
                String uCombinada,
                String uExpandida,
                boolean conforme,
                boolean marcado,
                Impreso impreso) {
            this(media, null, error, desviacion, lecturas, uRepetibilidad, uPatron, uResolucion, uResolucionEnCero,
                    uCombinada, uExpandida, conforme, marcado, impreso);
        }

        PointResult calculado() {
            return new PointResult(numero(media), numero(mediaPatron), numero(error), numero(desviacion), lecturas,
                    numero(uRepetibilidad), numero(uPatron), numero(uResolucion), numero(uResolucionEnCero),
                    numero(uCombinada), numero(uExpandida), conforme, marcado);
        }
    }

    /**
     * Lo que el informe imprime de un punto, el texto exacto: x̄ y E a la posición de la última cifra de U, s y U a dos
     * cifras con sus ceros (decidido el 2026-12-11). La desviación es nula con una sola lectura, y la media del patrón,
     * donde no se lee en cada toma (2026-12-15).
     */
    public record Impreso(String media, String mediaPatron, String error, String desviacion, String uExpandida) {

        /** Sin patrón por toma. */
        public Impreso(String media, String error, String desviacion, String uExpandida) {
            this(media, null, error, desviacion, uExpandida);
        }

        PrintedPoint comoSeImprime(Resultado resultado) {
            return new PrintedPoint(numero(media), numero(mediaPatron), numero(error), numero(desviacion),
                    numero(uExpandida), resultado.conforme(), resultado.marcado());
        }
    }

    private static Parametro parametro(ParameterEvaluation evaluado) {
        return new Parametro(evaluado.id(), evaluado.obsoleto(), evaluado.idPatron(),
                evaluado.patrones().stream()
                        .map(p -> new Patron(p.copia().id(), texto(p.uTipica()), p.vigente(), p.otraUnidad()))
                        .toList(),
                evaluado.pruebas().stream()
                        .map(prueba -> new Prueba(prueba.id(), prueba.puntos().stream()
                                .map(CalibrationResults::punto)
                                .toList()))
                        .toList());
    }

    private static Punto punto(PointEvaluation evaluado) {
        PointResult r = evaluado.resultado();
        PrintedPoint i = evaluado.impreso();

        return new Punto(evaluado.id(), texto(evaluado.referencia()), evaluado.completo(), r == null ? null
                : new Resultado(texto(r.media()), texto(r.mediaPatron()), texto(r.error()), texto(r.desviacion()),
                        r.lecturas(), texto(r.uRepetibilidad()), texto(r.uPatron()), texto(r.uResolucion()),
                        texto(r.uResolucionEnCero()), texto(r.uCombinada()), texto(r.uExpandida()), r.conforme(),
                        r.marcado(), new Impreso(texto(i.media()), texto(i.mediaPatron()), texto(i.error()),
                                texto(i.desviacion()), texto(i.uExpandida()))));
    }

    private static IllegalStateException incompleto(String que, UUID id) {
        return new IllegalStateException("Los resultados congelados de la calibración no traen " + que + " " + id
                + " de la plantilla congelada: el documento no es el que escribió el cierre");
    }

    private static String texto(BigDecimal valor) {
        return valor == null ? null : valor.toPlainString();
    }

    private static BigDecimal numero(String texto) {
        return texto == null ? null : new BigDecimal(texto);
    }
}

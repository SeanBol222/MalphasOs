package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.ParameterEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.PointEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.StandardEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.TestEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot.Parameter;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot.Point;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot.Test;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator.PointResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Lee lo que un reporte registró contra la plantilla de su tipo (lote 2, 2026-12-10): qué puntos están
 * completos, cuáles quedaron obsoletos porque la plantilla cambió, qué resultados se pueden calcular y qué falta
 * para cerrar. Pura: la plantilla —viva o congelada— y el registro entran, la lectura sale.
 *
 * <p><b>Se llama con un borrador y al cerrar, no con un cerrado</b> (2026-12-11): el cierre congela lo que dice,
 * {@link CalibrationResults}, y un informe cerrado se lee de ahí. Solo un documento de la versión 3, cerrado antes de
 * eso, se recalcula aquí contra su plantilla congelada.
 *
 * <p><b>Un parámetro es obsoleto</b> si lo registrado en el borrador es de una versión de la plantilla que ya no
 * existe: otra unidad, un punto que ya no está —un punto que cambia se retira y nace otro, V70—, una lectura
 * más allá de las que su prueba declara o una lectura del patrón en un punto que no la admite (V71). Decidido el
 * 2026-12-10 (D2): no se calcula nada sobre él y no se puede cerrar hasta que el ingeniero vuelva a enviar el
 * parámetro, porque calcular sobre un punto ajeno diría algo falso en un informe firmado.
 *
 * <p><b>Qué patrón decide la incertidumbre</b> (D3, decidido otra vez el 2026-12-10): el de mayor incertidumbre
 * típica {@code U/k} de los del parámetro, para todos sus puntos; con empate, el de identificador más bajo. El
 * ingeniero no escoge un patrón por punto, y nunca decide el más favorable.
 *
 * <p><b>Contra qué se calcula el error de un punto</b> (V71, decidido por el usuario el 2026-12-10): contra su
 * valor nominal si lo tiene —el patrón lo genera: simulador, pesas, volumen—, contra la carga en una prueba de
 * posiciones, y contra la lectura del patrón en un punto libre, que se toma con la condición del momento. Un punto
 * libre sin esa lectura está incompleto, como uno sin todas sus lecturas. <b>Una lectura del patrón por punto, también
 * en la repetibilidad</b> (decidido por el usuario el 2026-12-16): el patrón se lee una vez y el equipo en cada toma, de
 * modo que {@code E = x̄ − p} y {@code s} es la de las lecturas del equipo.
 */
public final class CalibrationEvaluator {

    private CalibrationEvaluator() {
    }

    /**
     * @param plantilla la plantilla vigente en un borrador, o la que el cierre congeló en uno cerrado
     * @param registro lo que el reporte registró; vacío si no tiene sección
     * @param anteriores la resolución del último reporte cerrado del equipo por parámetro, solo una sugerencia
     * @param hoy el día contra el que se dice si el certificado de un patrón vale: hoy en un borrador, el del cierre
     *     en un reporte cerrado
     */
    public static CalibrationEvaluation evaluate(
            CalibrationSnapshot plantilla, CalibrationRecord registro, Map<UUID, BigDecimal> anteriores, LocalDate hoy) {
        return evaluate(plantilla, registro, anteriores, hoy, null);
    }

    /**
     * Lo mismo, diciendo con qué resultado se cierra, porque de él depende lo que falta (decidido el 2026-12-10):
     *
     * <ul>
     *   <li>{@code FUERA_DE_SERVICIO} exime de las lecturas del equipo, de la lectura del patrón en los puntos
     *       libres y de la resolución —a un equipo que no enciende no se le puede tomar una lectura ni comparar con
     *       nada, y sin lecturas no hay resolución que hace falta—, pero no de las cuatro condiciones ambientales ni
     *       de un patrón por parámetro, con el certificado vigente y en la unidad del parámetro;
     *   <li>{@code OPERATIVO} no se admite con un punto fuera del EMP.
     * </ul>
     *
     * <p>Es lo mismo que el cierre exige: lo que la pantalla dice que falta es lo que el servidor rechaza.
     */
    public static CalibrationEvaluation evaluate(
            CalibrationSnapshot plantilla,
            CalibrationRecord registro,
            Map<UUID, BigDecimal> anteriores,
            LocalDate hoy,
            ServiceResult resultado) {
        boolean sinLecturas = resultado == ServiceResult.FUERA_DE_SERVICIO;

        List<ParameterEvaluation> parametros = new ArrayList<>();
        List<String> faltantes = new ArrayList<>();
        int total = 0;
        int completos = 0;
        int obsoletos = 0;
        boolean hayNoConforme = false;

        for (String falta : registro.condiciones().faltantes()) {
            faltantes.add("Condiciones ambientales: falta la " + falta);
        }

        for (Parameter parametro : plantilla.parametros()) {
            Optional<ParameterRecord> guardado = registro.parametro(parametro.id());
            boolean obsoleto = guardado.map(g -> esObsoleto(parametro, g)).orElse(false);
            List<StandardEvaluation> copiados = guardado.map(g -> g.patrones().stream()
                            .map(copia -> new StandardEvaluation(copia, copia.uTipica(), copia.vigenteEl(hoy),
                                    !copia.idUnidad().equals(parametro.idUnidad())))
                            .toList())
                    .orElse(List.of());
            // Solo lo copiado en la unidad de hoy entra al presupuesto: una U en kPa no es una U en mmHg.
            List<StandardEvaluation> patrones = copiados.stream().filter(p -> !p.otraUnidad()).toList();
            StandardEvaluation elegido = patrones.isEmpty() ? null : patronDelParametro(patrones);
            BigDecimal resolucion = guardado.map(ParameterRecord::resolucion).orElse(null);

            List<TestEvaluation> pruebas = new ArrayList<>();
            int completosDelParametro = 0;
            int totalDelParametro = 0;
            int conLecturasQueFaltan = 0;
            int libresSinPatron = 0;

            for (Test prueba : parametro.pruebas()) {
                List<PointEvaluation> puntos = new ArrayList<>();
                for (Point punto : prueba.puntos()) {
                    PointEvaluation evaluado = punto(parametro, prueba, punto, guardado.orElse(null), obsoleto,
                            resolucion, elegido);
                    puntos.add(evaluado);
                    totalDelParametro++;
                    if (evaluado.completo() && !obsoleto) {
                        completosDelParametro++;
                    }
                    if (!lecturasCompletas(prueba, evaluado.lecturas())) {
                        conLecturasQueFaltan++;
                    }
                    if (prueba.admiteLecturaPatron(punto) && evaluado.lecturaPatron() == null) {
                        libresSinPatron++;
                    }
                    if (evaluado.resultado() != null && !evaluado.resultado().conforme()) {
                        hayNoConforme = true;
                    }
                }
                pruebas.add(new TestEvaluation(prueba.id(), prueba.forma(), prueba.repeticiones(), prueba.carga(), puntos));
            }

            total += totalDelParametro;
            completos += completosDelParametro;
            if (obsoleto) {
                obsoletos++;
                // Fuera de servicio no se toman lecturas: que las viejas esten obsoletas no impide cerrar.
                if (!sinLecturas) {
                    faltantes.add("«" + parametro.nombre() + "»: la calibración del catálogo cambió después de registrar"
                            + " sus lecturas; hay que volver a enviar el parámetro");
                }
            } else if (!sinLecturas) {
                // Fuera de servicio no se toma ninguna lectura, ni del equipo ni del patrón: a un equipo que no
                // enciende no se le compara con nada, y sin lecturas no hace falta su resolución.
                if (resolucion == null) {
                    faltantes.add("«" + parametro.nombre() + "»: falta la resolución del equipo");
                }
                if (conLecturasQueFaltan > 0) {
                    faltantes.add("«" + parametro.nombre() + "»: faltan lecturas en "
                            + conLecturasQueFaltan + " de " + totalDelParametro + " puntos");
                }
                if (libresSinPatron > 0) {
                    faltantes.add("«" + parametro.nombre() + "»: falta la lectura del patrón en " + libresSinPatron
                            + (libresSinPatron == 1 ? " punto libre" : " puntos libres"));
                }
            }
            if (patrones.isEmpty()) {
                faltantes.add("«" + parametro.nombre() + "»: falta elegir un patrón");
            }
            for (StandardEvaluation copiado : copiados) {
                if (copiado.otraUnidad()) {
                    faltantes.add("«" + parametro.nombre() + "»: el patrón " + copiado.copia().nombre()
                            + " se copió en otra unidad que la del parámetro; hay que elegirlo otra vez");
                } else if (!copiado.vigente()) {
                    faltantes.add("«" + parametro.nombre() + "»: el certificado del patrón " + copiado.copia().nombre()
                            + " (" + copiado.copia().certificado() + ") venció el " + copiado.copia().vencimiento());
                }
            }

            parametros.add(new ParameterEvaluation(parametro.id(), parametro.nombre(), parametro.idUnidad(),
                    parametro.unidad(), parametro.resolucionEnCero(), resolucion,
                    anteriores.get(parametro.id()), obsoleto, copiados, pruebas,
                    elegido == null ? null : elegido.copia().id()));
        }

        Set<UUID> deLaPlantilla = new TreeSet<>(Comparator.comparing(UUID::toString));
        plantilla.parametros().forEach(p -> deLaPlantilla.add(p.id()));
        int huerfanos = (int) registro.parametros().stream().filter(p -> !deLaPlantilla.contains(p.idParametro())).count();

        if (resultado == ServiceResult.OPERATIVO && hayNoConforme) {
            faltantes.add("Hay un punto fuera del error máximo permitido: el equipo no puede quedar operativo; el"
                    + " resultado es con restricciones o fuera de servicio");
        }

        return new CalibrationEvaluation(registro.condiciones(), parametros, total, completos, obsoletos, huerfanos,
                faltantes, hayNoConforme);
    }

    /** Si lo registrado de un parámetro es de una versión de la plantilla que ya no existe. */
    static boolean esObsoleto(Parameter parametro, ParameterRecord guardado) {
        if (!parametro.idUnidad().equals(guardado.idUnidad())) {
            return true;
        }

        for (PointRecord punto : guardado.puntos()) {
            Optional<Test> prueba = parametro.pruebaDe(punto.idPunto());
            if (prueba.isEmpty()) {
                return true;
            }
            if (punto.lecturas().stream().anyMatch(lectura -> lectura.secuencia() > prueba.get().repeticiones())) {
                return true;
            }
            // Una lectura del patrón en un punto con nominal o en una posición no es de esta plantilla: allí la
            // referencia es el nominal o la carga, y calcular ignorándola callaría lo que el ingeniero anotó.
            Point dePlantilla = parametro.punto(punto.idPunto()).orElseThrow();
            if (punto.lecturaPatron() != null && !prueba.get().admiteLecturaPatron(dePlantilla)) {
                return true;
            }
        }

        return false;
    }

    private static PointEvaluation punto(
            Parameter parametro,
            Test prueba,
            Point punto,
            ParameterRecord guardado,
            boolean obsoleto,
            BigDecimal resolucion,
            StandardEvaluation elegido) {

        Optional<PointRecord> registrado = guardado == null ? Optional.empty() : guardado.punto(punto.id());
        List<PointReading> lecturas = registrado.map(PointRecord::lecturas).orElse(List.of());
        BigDecimal lecturaPatron = registrado.map(PointRecord::lecturaPatron).orElse(null);

        // p: en un punto libre lo que marcó el patrón (V71), la carga en una posición, y si no el nominal.
        BigDecimal referencia = prueba.admiteLecturaPatron(punto) ? lecturaPatron
                : Test.POSICIONES.equals(prueba.forma()) ? prueba.carga()
                : punto.valor();

        // Completo: las lecturas 1..n de la prueba, ni una menos, y contra qué compararlas. Las obsoletas no cuentan,
        // pero se enseñan.
        boolean completo = lecturasCompletas(prueba, lecturas) && referencia != null;

        PointResult resultado = null;
        if (completo && !obsoleto && resolucion != null && elegido != null) {
            resultado = GumCalculator.point(referencia,
                    lecturas.stream().map(PointReading::valor).toList(), punto.emp(), resolucion,
                    parametro.resolucionEnCero(), elegido.uTipica());
        }

        return new PointEvaluation(punto.id(), punto.orden(), punto.valor(), punto.posicion(), punto.emp(),
                punto.empInterpolado(), lecturaPatron, referencia, lecturas, completo, resultado,
                resultado == null ? null : GumCalculator.printed(resultado));
    }

    /** Las lecturas 1..n que la prueba declara, ni una menos ni una de más. */
    private static boolean lecturasCompletas(Test prueba, List<PointReading> lecturas) {
        return lecturas.size() == prueba.repeticiones()
                && lecturas.stream().map(PointReading::secuencia).distinct().count() == prueba.repeticiones()
                && lecturas.stream().allMatch(l -> l.secuencia() >= 1 && l.secuencia() <= prueba.repeticiones());
    }

    /**
     * El patrón que decide la incertidumbre del parámetro: el de mayor {@code U/k} (D3). Con empate, el de
     * identificador más bajo.
     */
    private static StandardEvaluation patronDelParametro(List<StandardEvaluation> patrones) {
        StandardEvaluation mayor = patrones.getFirst();
        for (StandardEvaluation patron : patrones) {
            int comparacion = patron.uTipica().compareTo(mayor.uTipica());
            // Con empate manda el identificador más bajo: el orden en que se eligieron no sobrevive a guardar el
            // reporte, que escribe los patrones por identificador, y el resultado no puede depender de él.
            if (comparacion > 0 || (comparacion == 0
                    && patron.copia().id().toString().compareTo(mayor.copia().id().toString()) < 0)) {
                mayor = patron;
            }
        }

        return mayor;
    }
}

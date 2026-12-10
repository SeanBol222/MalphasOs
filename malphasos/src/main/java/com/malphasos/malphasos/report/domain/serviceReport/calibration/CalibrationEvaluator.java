package com.malphasos.malphasos.report.domain.serviceReport.calibration;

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
 * <p><b>Un parámetro es obsoleto</b> si lo registrado en el borrador es de una versión de la plantilla que ya no
 * existe: otra unidad, un punto que ya no está —un punto que cambia se retira y nace otro, V70— o una lectura
 * más allá de las que su prueba declara. Decidido el 2026-12-10 (D2): no se calcula nada sobre él y no se puede
 * cerrar hasta que el ingeniero vuelva a enviar el parámetro, porque calcular sobre un punto ajeno diría algo
 * falso en un informe firmado.
 *
 * <p><b>Qué patrón decide la incertidumbre de un punto</b> (D3): el que el ingeniero dijo para ese punto o, si
 * no dijo, el de mayor incertidumbre típica {@code U/k} de los del parámetro. Nunca el más favorable.
 */
public final class CalibrationEvaluator {

    private CalibrationEvaluator() {
    }

    /**
     * @param plantilla la plantilla vigente en un borrador, o la que el cierre congeló en uno cerrado
     * @param registro lo que el reporte registró; vacío si no tiene sección
     * @param anteriores la resolución del último reporte cerrado del equipo por parámetro, solo una sugerencia
     * @param hoy el día contra el que se dice si el certificado de un patrón vale
     */
    public static CalibrationEvaluation evaluate(
            CalibrationSnapshot plantilla, CalibrationRecord registro, Map<UUID, BigDecimal> anteriores, LocalDate hoy) {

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
            List<StandardEvaluation> patrones = guardado.map(g -> g.patrones().stream()
                            .map(copia -> new StandardEvaluation(copia, copia.uTipica(), copia.vigenteEl(hoy)))
                            .toList())
                    .orElse(List.of());
            BigDecimal resolucion = guardado.map(ParameterRecord::resolucion).orElse(null);

            List<TestEvaluation> pruebas = new ArrayList<>();
            int completosDelParametro = 0;
            int totalDelParametro = 0;

            for (Test prueba : parametro.pruebas()) {
                List<PointEvaluation> puntos = new ArrayList<>();
                for (Point punto : prueba.puntos()) {
                    PointEvaluation evaluado = punto(parametro, prueba, punto, guardado.orElse(null), obsoleto,
                            resolucion, patrones);
                    puntos.add(evaluado);
                    totalDelParametro++;
                    if (evaluado.completo() && !obsoleto) {
                        completosDelParametro++;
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
                faltantes.add("«" + parametro.nombre() + "»: la plantilla cambio despues de registrar sus lecturas;"
                        + " hay que volver a enviar el parametro");
            } else {
                if (resolucion == null) {
                    faltantes.add("«" + parametro.nombre() + "»: falta la resolucion del equipo");
                }
                if (patrones.isEmpty()) {
                    faltantes.add("«" + parametro.nombre() + "»: falta elegir un patron");
                }
                if (completosDelParametro < totalDelParametro) {
                    faltantes.add("«" + parametro.nombre() + "»: faltan lecturas en "
                            + (totalDelParametro - completosDelParametro) + " de " + totalDelParametro + " puntos");
                }
            }

            parametros.add(new ParameterEvaluation(parametro.id(), parametro.nombre(), parametro.idUnidad(),
                    parametro.unidad(), parametro.resolucionEnCero(), resolucion,
                    anteriores.get(parametro.id()), obsoleto, patrones, pruebas));
        }

        Set<UUID> deLaPlantilla = new TreeSet<>(Comparator.comparing(UUID::toString));
        plantilla.parametros().forEach(p -> deLaPlantilla.add(p.id()));
        int huerfanos = (int) registro.parametros().stream().filter(p -> !deLaPlantilla.contains(p.idParametro())).count();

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
            List<StandardEvaluation> patrones) {

        Optional<PointRecord> registrado = guardado == null ? Optional.empty() : guardado.punto(punto.id());
        List<PointReading> lecturas = registrado.map(PointRecord::lecturas).orElse(List.of());
        UUID idPatron = registrado.map(PointRecord::idPatron).orElse(null);

        // Completo: las lecturas 1..n de la prueba, ni una menos. Las obsoletas no cuentan, pero se enseñan.
        boolean completo = lecturas.size() == prueba.repeticiones()
                && lecturas.stream().map(PointReading::secuencia).distinct().count() == prueba.repeticiones()
                && lecturas.stream().allMatch(l -> l.secuencia() >= 1 && l.secuencia() <= prueba.repeticiones());

        PointResult resultado = null;
        UUID usado = null;
        if (completo && !obsoleto && resolucion != null && !patrones.isEmpty()) {
            StandardEvaluation elegido = patronDelPunto(patrones, idPatron);
            usado = elegido.copia().id();
            BigDecimal referencia = CalibrationSnapshot.Test.POSICIONES.equals(prueba.forma()) ? prueba.carga() : punto.valor();
            resultado = GumCalculator.point(referencia,
                    lecturas.stream().map(PointReading::valor).toList(), punto.emp(), resolucion,
                    parametro.resolucionEnCero(), elegido.uTipica());
        }

        return new PointEvaluation(punto.id(), punto.orden(), punto.valor(), punto.posicion(), punto.emp(),
                punto.empInterpolado(), idPatron, usado, lecturas, completo, resultado,
                resultado == null ? null : GumCalculator.printed(resultado));
    }

    /**
     * El patrón que decide la incertidumbre del punto: el que se dijo, si es del parámetro, y si no el de mayor
     * {@code U/k} (D3). Con empate, el primero que se eligió.
     */
    private static StandardEvaluation patronDelPunto(List<StandardEvaluation> patrones, UUID idPatron) {
        if (idPatron != null) {
            Optional<StandardEvaluation> dicho =
                    patrones.stream().filter(p -> p.copia().id().equals(idPatron)).findFirst();
            if (dicho.isPresent()) {
                return dicho.get();
            }
        }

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

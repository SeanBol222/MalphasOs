package com.malphasos.malphasos.report.application.services.serviceReport.sheet;

import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationFormat.conUnidad;
import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationFormat.enFrase;
import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationFormat.limpio;
import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationFormat.medido;
import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.SheetFormat.SIN_DATO;
import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.SheetFormat.fechaCorta;
import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.SheetFormat.oRaya;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.ReportDocumentView;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSource;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ReportState;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.AmbientConditions;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.ParameterEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.PointEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.StandardEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationEvaluation.TestEvaluation;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.GumCalculator.PrintedPoint;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Compone el informe de calibración de un reporte tal como se imprime (2026-12-11), sobre la maqueta que el usuario
 * aprobó ese día: «Informe genérico» del lienzo «Informe de calibración». Reemplaza al informe técnico en todo
 * reporte cuyo documento lleva la plantilla de calibración.
 *
 * <p><b>No calcula ni redondea ningún resultado.</b> Lo que la calibración dice llega de {@link CalibrationSource}:
 * lo congelado al cerrar en un reporte cerrado, lo calculado en vivo en un borrador; de cada punto se toma el texto
 * impreso y aquí solo se le pone la coma y el signo ({@link CalibrationFormat}). Contar cuántos puntos son conformes y
 * cuál tiene el mayor error es leer, no calcular.
 *
 * <p>Lo que decidió el usuario y vive aquí: sin garantía de ninguna clase —ni la de la orden ni la de la empresa: una
 * calibración dice cómo midió el equipo ese día—, sin código de formato en el pie, como mucho dos correos del
 * cliente, el rango del modelo en la portada, «Sí *» con su leyenda solo donde se usa, «†» tras un EMP interpolado,
 * la cabecera de la referencia según los puntos de la prueba y «‡» en el patrón que decide la U solo cuando el
 * parámetro tiene más de uno.
 *
 * <p>Sin estado y sin dependencias, como {@link ReportSheetComposer}, del que comparte la tarjeta del cliente, el
 * ingreso, el relato y las firmas.
 */
public final class CalibrationSheetComposer {

    static final String GUM = "La incertidumbre expandida U de cada resultado se evaluó según la Guía para la"
            + " expresión de la incertidumbre de medida (GUM, JCGM 100:2008). Se combinan en cuadratura la"
            + " incertidumbre típica del patrón —la U de su certificado dividida por su k—, la de la resolución del"
            + " equipo, como distribución rectangular (d / 2√3), y en la repetibilidad la de la media de las lecturas"
            + " (s / √n). El resultado se multiplica por el factor de cobertura k = 2, que corresponde a un nivel de"
            + " confianza de aproximadamente 95 % para una distribución normal.";

    /**
     * La misma frase cuando algún punto del informe lleva el patrón leído en cada toma (2026-12-15): la repetibilidad se
     * calcula entonces sobre las diferencias entre el equipo y el patrón, y es su media la que entra al presupuesto.
     */
    static final String GUM_POR_TOMA = GUM.replace("la de la media de las lecturas (s / √n)",
            "la de la media de las diferencias entre el equipo y el patrón (s / √n)");

    static final String ACEPTACION_SIMPLE = "Regla de decisión: aceptación simple (ILAC-G8). Un punto es conforme si"
            + " el valor absoluto de su error no supera el error máximo permitido, |E| ≤ EMP; la incertidumbre se"
            + " informa junto a cada resultado y no se resta del EMP.";

    static final String LEYENDA_ASTERISCO = "Conforme, pero |E| + U supera el EMP: con la incertidumbre de la medición"
            + " no se puede asegurar con un 95 % de confianza que el error esté dentro del EMP.";

    static final String RESOLUCION_EN_CERO = "la resolución cuenta dos veces: al poner el equipo en cero y al leer la"
            + " carga.";

    static final String OBSOLETO = "Las lecturas de este parámetro se registraron con una versión de la plantilla"
            + " que ya no existe: hay que volver a enviarlas, y hasta entonces no se calcula nada sobre ellas.";

    private static final Map<String, String> PRUEBAS = Map.of(
            CalibrationSnapshot.Test.EXACTITUD, "Exactitud",
            CalibrationSnapshot.Test.POSICIONES, "Posiciones",
            CalibrationSnapshot.Test.REPETIBILIDAD, "Repetibilidad");

    private static final List<String> NUMEROS = List.of(
            "cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve", "diez");

    /** El final de la nota bajo el plato de una balanza: las filas se leen contra el dibujo. */
    static final String NUMERO_DEL_DIBUJO = "El número de cada fila es el del dibujo.";

    /**
     * Cuántas cargas caben en columnas en la repetibilidad de una balanza (lote B): tres, que es también lo más que
     * admite una calibración de balanzas (decidido por el usuario el 2026-12-15). Un documento que traiga más sale en
     * renglones, como en cualquier equipo. Es también el tope de las tomas en una de termometría.
     */
    static final int CARGAS_EN_COLUMNAS = 3;

    /** Cuántas lecturas por línea en la rejilla de la repetibilidad, como mucho. */
    static final int LECTURAS_POR_LINEA = 10;

    private CalibrationSheetComposer() {
    }

    public static CalibrationSheet compose(ReportDocumentView vista, CalibrationSource.Outcome calibracion) {
        ServiceReport reporte = vista.reporte();
        ReportDocument documento = vista.documento();
        ReportDocument.Orden orden = documento.orden();
        ReportDocument.Equipo equipo = documento.equipo();
        ReportDocument.Empresa empresa = documento.empresa();
        CalibrationSnapshot plantilla = calibracion.plantilla();
        CalibrationEvaluation evaluacion = calibracion.evaluacion();

        LocalDate fecha = ReportSheetComposer.fechaDelServicio(vista);
        Cuenta total = Cuenta.de(evaluacion.parametros());
        CalibrationSheet.Estado estado = new CalibrationSheet.Estado(
                ReportSheetComposer.resultado(reporte),
                fechaCorta(fecha),
                // Fuera de servicio, «—» en la próxima calibración: antes hay que repararlo (decidido el 2026-12-11).
                reporte.getResultado() == ServiceResult.FUERA_DE_SERVICIO ? SIN_DATO
                        : fechaCorta(ReportSheetComposer.proximoServicio(fecha, orden.periodicidad())),
                total.conformes(),
                total.marcados == 0 ? null : total.marcados + " con *");

        // La familia decide el diseño (lote B): la congelada en un cerrado, la de hoy en un borrador.
        List<CalibrationSheet.Parametro> parametros = new ArrayList<>();
        for (int i = 0; i < evaluacion.parametros().size(); i++) {
            parametros.add(parametro(i + 1, evaluacion.parametros().get(i), plantilla,
                    reporte.getEstado() != ReportState.FINALIZADO));
        }

        return new CalibrationSheet(
                reporte.getEstado() != ReportState.FINALIZADO,
                reporte.numero(),
                orden.numero(),
                empresa == null ? null : empresa.nombre(),
                ReportSheetComposer.dataUri(vista.logo()),
                ReportSheetComposer.lineaDelEquipo(equipo),
                reporte.getId(),
                estado,
                ReportSheetComposer.cliente(documento.cliente()),
                new CalibrationSheet.Equipo(
                        oRaya(equipo.marca()) + " · " + oRaya(equipo.modelo()),
                        oRaya(equipo.numeroInventario()),
                        ServiceReport.numeroDe(reporte.getIdEquipoCliente()),
                        documento.cliente().area(),
                        oRaya(equipo.serie()),
                        equipo.riesgo() == null ? SIN_DATO
                                : ReportSheetComposer.RIESGO.getOrDefault(equipo.riesgo(), equipo.riesgo()),
                        ReportSheetComposer.alimentacion(equipo),
                        oRaya(equipo.rango())),
                ReportSheetComposer.ingreso(reporte),
                oRaya(plantilla.metodo()),
                condiciones(evaluacion.condiciones()),
                trazabilidad(evaluacion.parametros()),
                notasTrazabilidad(evaluacion.parametros()),
                parametros,
                resumen(evaluacion.parametros()),
                incertidumbre(plantilla, evaluacion.parametros()),
                conformidad(plantilla, evaluacion.parametros(), total),
                ReportSheetComposer.relato(reporte),
                reporte.getObservaciones() == null ? "Ninguna." : reporte.getObservaciones(),
                aclaracion(empresa),
                reproduccion(empresa),
                ReportSheetComposer.firmas(vista),
                // Sin el código de formato, decidido por el usuario: solo la dirección y el teléfono.
                empresa == null ? "" : ReportSheetComposer.unir(" · ",
                        ReportSheetComposer.unir(", ", empresa.direccion(), empresa.ciudad()), empresa.movil()),
                equipo.numeroHojaVida());
    }

    /**
     * La aclaración del informe de calibración que la empresa tenía al congelarse el documento (V73), y nada si no la
     * tenía: un documento anterior a V73 no trae la clave y la lee nula. Nunca la aclaración del informe técnico, que
     * habla de mantenimiento.
     */
    static String aclaracion(ReportDocument.Empresa empresa) {
        return empresa == null ? null : empresa.aclaracionCalibracion();
    }

    /** La frase contra la reproducción parcial, con el nombre de la empresa como lo congeló el documento. */
    static String reproduccion(ReportDocument.Empresa empresa) {
        String quien = empresa == null || empresa.nombre() == null || empresa.nombre().isBlank()
                ? "quien lo emite" : empresa.nombre();

        return "Este informe solo puede reproducirse completo; su reproducción parcial requiere la autorización"
                + " escrita de " + quien + (quien.endsWith(".") ? "" : ".");
    }

    private static CalibrationSheet.Condiciones condiciones(AmbientConditions condiciones) {
        return new CalibrationSheet.Condiciones(
                conUnidad(limpio(condiciones.temperaturaInicial()), "°C") + " → "
                        + conUnidad(limpio(condiciones.temperaturaFinal()), "°C"),
                conUnidad(limpio(condiciones.humedadInicial()), "%HR") + " → "
                        + conUnidad(limpio(condiciones.humedadFinal()), "%HR"),
                condiciones.presion() == null ? "No registrada" : conUnidad(limpio(condiciones.presion()), "hPa"));
    }

    // ---------------------------------------------------------------------------------------------- trazabilidad

    /** Los patrones de cada parámetro en su unidad: lo copiado en otra no entra al presupuesto y no se imprime. */
    private static List<StandardEvaluation> patrones(ParameterEvaluation parametro) {
        return parametro.patrones().stream().filter(patron -> !patron.otraUnidad()).toList();
    }

    /** Si el patrón decide la U de un parámetro que tiene más de uno: es el que va con ‡. */
    private static boolean decide(ParameterEvaluation parametro, CalibrationStandardCopy copia) {
        return patrones(parametro).size() > 1 && copia.id().equals(parametro.idPatron());
    }

    /**
     * Cada patrón una vez, aunque se usara en dos parámetros, con la U de cada uno en su unidad. Uno renovado entre dos
     * copias —otro certificado— sale dos veces, porque son dos certificados.
     */
    private static List<CalibrationSheet.Patron> trazabilidad(List<ParameterEvaluation> parametros) {
        Map<String, CalibrationStandardCopy> fichas = new LinkedHashMap<>();
        Map<String, List<String>> usos = new LinkedHashMap<>();
        Map<String, List<String>> incertidumbres = new LinkedHashMap<>();
        Map<String, Boolean> deciden = new LinkedHashMap<>();

        for (ParameterEvaluation parametro : parametros) {
            for (StandardEvaluation patron : patrones(parametro)) {
                CalibrationStandardCopy copia = patron.copia();
                String clave = copia.id() + "|" + copia.certificado();
                fichas.putIfAbsent(clave, copia);
                usos.computeIfAbsent(clave, c -> new ArrayList<>()).add(parametro.nombre());
                incertidumbres.computeIfAbsent(clave, c -> new ArrayList<>())
                        .add("±" + conUnidad(limpio(copia.incertidumbre()), parametro.unidad()) + " · k = "
                                + limpio(copia.factorCobertura()));
                deciden.merge(clave, decide(parametro, copia), Boolean::logicalOr);
            }
        }

        return fichas.entrySet().stream()
                .map(entrada -> {
                    CalibrationStandardCopy copia = entrada.getValue();
                    String clave = entrada.getKey();

                    return new CalibrationSheet.Patron(
                            copia.nombre(),
                            deciden.get(clave),
                            ReportSheetComposer.unir(" · ", ReportSheetComposer.unir(" ", copia.marca(), copia.modelo()),
                                    "Serie " + copia.serie(),
                                    copia.codigoInterno() == null ? null : "Código " + copia.codigoInterno()),
                            copia.certificado(),
                            fechaCorta(copia.fechaCalibracion()),
                            "vence " + fechaCorta(copia.vencimiento()),
                            oRaya(copia.empresaCalibradora()),
                            usos.get(clave),
                            incertidumbres.get(clave));
                })
                .toList();
    }

    /**
     * «‡ El patrón que decide la incertidumbre de masa: el de mayor U / k de los tres.», por parámetro, con el nombre
     * del parámetro en la frase como en las demás ({@link CalibrationFormat#enFrase}).
     */
    private static List<String> notasTrazabilidad(List<ParameterEvaluation> parametros) {
        return parametros.stream()
                .filter(parametro -> patrones(parametro).size() > 1 && parametro.idPatron() != null)
                .map(parametro -> "‡ El patrón que decide la incertidumbre de " + enFrase(parametro.nombre())
                        + ": el de mayor U / k de los " + enLetras(patrones(parametro).size()) + ".")
                .toList();
    }

    // ---------------------------------------------------------------------------------------------- parámetros

    private static CalibrationSheet.Parametro parametro(
            int numero, ParameterEvaluation parametro, CalibrationSnapshot plantilla, boolean borrador) {
        String meta = ReportSheetComposer.unir(" · ",
                "Unidad " + parametro.unidad(),
                parametro.resolucion() == null ? "Resolución sin registrar"
                        : "Resolución d = " + conUnidad(limpio(parametro.resolucion()), parametro.unidad())
                                + (parametro.resolucionEnCero() ? ", también en cero" : ""),
                patronesDelParametro(parametro));

        return new CalibrationSheet.Parametro(numero, parametro.nombre(), meta, parametro.obsoleto() ? OBSOLETO : null,
                parametro.pruebas().stream().map(prueba -> prueba(parametro, prueba, plantilla, borrador)).toList());
    }

    /** «Patrón: termohigrómetro digital KTJ TA218B», o «Patrones: pesa 5 kg, pesa 10 kg y pesa 20 kg». */
    private static String patronesDelParametro(ParameterEvaluation parametro) {
        List<StandardEvaluation> suyos = patrones(parametro);
        if (suyos.isEmpty()) {
            return "Sin patrón";
        }
        if (suyos.size() == 1) {
            CalibrationStandardCopy copia = suyos.get(0).copia();

            return "Patrón: " + enFrase(ReportSheetComposer.unir(" ", copia.nombre(), copia.marca(), copia.modelo()));
        }

        return "Patrones: " + enumerar(suyos.stream().map(patron -> enFrase(patron.copia().nombre())).toList());
    }

    /**
     * Una prueba. En una balanza (lote B) las posiciones que se dejan situar van con el plato en lugar de la gráfica,
     * y el resto como en cualquier equipo. La repetibilidad de una a {@link #CARGAS_EN_COLUMNAS} puntos, en una balanza
     * o en termometría, si cabe a lo ancho ({@link CalibrationColumnsFit}):
     *
     * <ul>
     *   <li>con algún punto libre, las tomas, con el patrón y el equipo de cada una y la gráfica de 340 × 200 bajo los
     *       resultados (2026-12-15);
     *   <li>con todos nominales, las columnas, con la gráfica estrecha, también en termometría;
     *   <li>y si un punto libre guardó la lectura única del patrón de antes —un cerrado que se firmó así—, los
     *       renglones, como en cualquier equipo.
     * </ul>
     *
     * <p>Con números largos (2026-12-16, maqueta {@code Gen-Balanza-2-Largos}), en una balanza o en termometría, cada
     * prueba decide por su cuenta con {@link CalibrationColumnsFit}: la exactitud que no cabe junto a la gráfica de 300
     * va con la de 220 y menos relleno, las posiciones que no caben junto al plato van con menos relleno, y las columnas
     * que no caben a lo ancho se apilan —antes salían en renglones, que piden más—. Ningún texto cambia.
     *
     * <p>En renglones, nada medido se pierde (2026-12-15): un punto con el patrón leído en cada toma lleva en su celda
     * de lecturas dos bloques, «Patrón» y «Equipo», cada uno con sus tomas en la rejilla de siempre, y su referencia es
     * la media del patrón; así se puede comprobar su {@code s}. Los demás puntos salen exactamente como antes.
     */
    private static CalibrationSheet.Prueba prueba(ParameterEvaluation parametro, TestEvaluation prueba,
            CalibrationSnapshot plantilla, boolean borrador) {
        boolean balanzas = plantilla.esDeBalanzas();
        boolean disenoPropio = balanzas || plantilla.esDeTermometria();
        boolean posiciones = CalibrationSnapshot.Test.POSICIONES.equals(prueba.forma());
        boolean repetibilidad = CalibrationSnapshot.Test.REPETIBILIDAD.equals(prueba.forma());
        BigDecimal d = parametro.resolucion();
        List<PointEvaluation> puntos = prueba.puntos();
        CalibrationSheet.Plato plato = balanzas && posiciones
                ? CalibrationPlate.of(puntos.stream().map(PointEvaluation::posicion).toList()).orElse(null)
                : null;
        boolean conNominal = puntos.stream().anyMatch(punto -> punto.valor() != null);
        boolean libres = puntos.stream().anyMatch(punto -> punto.valor() == null);
        boolean mezcla = !posiciones && conNominal && libres;
        // Con el patrón en cada toma: lo dicen sus lecturas, o en un borrador que no traiga la lectura única de antes.
        java.util.function.Predicate<PointEvaluation> porToma = punto -> repetibilidad && punto.valor() == null
                && punto.lecturaPatron() == null && (borrador || !punto.lecturasPatron().isEmpty());
        long cuantosPorToma = puntos.stream().filter(porToma).count();
        boolean todosPorToma = cuantosPorToma > 0 && cuantosPorToma == puntos.size();
        boolean referenciaMixta = mezcla || (cuantosPorToma > 0 && !todosPorToma);
        int tomasDeLaPrueba = Math.max(prueba.repeticiones(), puntos.stream()
                .flatMap(punto -> Stream.concat(punto.lecturas().stream(), punto.lecturasPatron().stream()))
                .mapToInt(PointReading::secuencia).max().orElse(0));

        List<CalibrationSheet.Fila> filas = new ArrayList<>();
        List<CalibrationChart.Entrada> entradas = new ArrayList<>();
        for (int i = 0; i < puntos.size(); i++) {
            PointEvaluation punto = puntos.get(i);
            PrintedPoint impreso = punto.impreso();
            List<String> lecturas = punto.lecturas().stream().map(PointReading::valor)
                    .map(valor -> medido(valor, d)).toList();
            boolean suyasPorToma = porToma.test(punto);

            filas.add(new CalibrationSheet.Fila(
                    // Con el plato, el número va aparte, en la marca de la fila: el mismo del dibujo.
                    plato != null ? punto.posicion() : etiqueta(posiciones, i, punto),
                    referencia(prueba, punto, d),
                    referenciaMixta ? (punto.valor() != null ? "nominal" : suyasPorToma ? "media del patrón" : "patrón")
                            : null,
                    lecturas.isEmpty() ? SIN_DATO : lecturas.get(0),
                    !repetibilidad ? List.of()
                            : suyasPorToma ? enLineas(porNumero(punto.lecturas(), tomasDeLaPrueba, d))
                            : enLineas(lecturas),
                    impreso == null ? SIN_DATO : CalibrationFormat.numero(plano(impreso.media())),
                    impreso == null ? SIN_DATO : CalibrationFormat.error(plano(impreso.error())),
                    impreso == null ? SIN_DATO : CalibrationFormat.numero(plano(impreso.desviacion())),
                    impreso == null ? SIN_DATO : CalibrationFormat.incertidumbre(plano(impreso.uExpandida())),
                    CalibrationFormat.emp(punto.emp(), punto.empInterpolado()),
                    impreso == null ? SIN_DATO : impreso.conforme() ? "Sí" : "No",
                    impreso != null && impreso.marcado(),
                    impreso != null && !impreso.conforme(),
                    suyasPorToma ? enLineas(porNumero(punto.lecturasPatron(), tomasDeLaPrueba, d)) : List.of()));
            entradas.add(new CalibrationChart.Entrada(
                    posiciones ? String.valueOf(i + 1) : "X" + (i + 1),
                    impreso == null ? null : impreso.error(),
                    impreso == null ? null : impreso.uExpandida(),
                    punto.emp(),
                    impreso != null && impreso.conforme()));
        }

        // Las tomas del patrón y del equipo de un renglón, en líneas que quepan a lo ancho (2026-12-15).
        if (cuantosPorToma > 0) {
            String columnaReferencia = todosPorToma ? "Media del patrón" : "Referencia";
            int porLinea = CalibrationColumnsFit.tomasPorLinea(filas, columnaReferencia,
                    Math.max(1, Math.min(LECTURAS_POR_LINEA, prueba.repeticiones())));
            filas.replaceAll(fila -> fila.conPatronPorToma() ? conLineasDe(fila, porLinea) : fila);
        }

        CalibrationSheet.Nota nota = nota(puntos);
        // Un diseño propio en una balanza o en termometría, con pocos puntos de repetibilidad.
        boolean propio = repetibilidad && disenoPropio && !puntos.isEmpty()
                && puntos.size() <= CARGAS_EN_COLUMNAS;
        // La lectura única del patrón en la repetibilidad, de antes del patrón en cada toma: solo en un cerrado.
        boolean deAntes = puntos.stream().anyMatch(punto -> punto.lecturaPatron() != null);

        // Las tomas, con algún punto libre, si caben; si no, renglones.
        CalibrationSheet.Tomas tomas = propio && libres && !deAntes ? tomas(prueba, filas, d) : null;
        if (tomas != null && !CalibrationColumnsFit.cabe(tomas)) {
            tomas = null;
        }
        // Las columnas, con todos los puntos nominales; si no caben a lo ancho, apiladas (2026-12-16).
        CalibrationSheet.Columnas columnas = propio && !libres
                ? columnas(filas, prueba.repeticiones(), conNominal ? null : "Patrón")
                : null;
        boolean largos = columnas != null && !CalibrationColumnsFit.cabe(columnas);

        String columnaPunto = posiciones ? "Posición" : "Punto";
        String columnaReferencia = posiciones ? "Carga" : todosPorToma ? "Media del patrón"
                : referenciaMixta ? "Referencia" : conNominal ? "Nominal" : "Patrón";
        // La exactitud y las posiciones con números largos, solo en un diseño propio.
        if (!repetibilidad && disenoPropio) {
            largos = plato != null ? !CalibrationColumnsFit.cabeJuntoAlPlato(filas, columnaPunto, columnaReferencia)
                    : !CalibrationColumnsFit.cabeJuntoALaGrafica(filas, columnaPunto, columnaReferencia);
        }

        return new CalibrationSheet.Prueba(
                PRUEBAS.getOrDefault(prueba.forma(), prueba.forma()),
                descripcion(prueba, d, parametro.unidad()) + (plato != null ? " del plato" : ""),
                repetibilidad,
                columnaPunto,
                columnaReferencia,
                !repetibilidad ? null
                        : (cuantosPorToma > 0 ? "Lecturas del patrón y del equipo" : "Lecturas del equipo")
                                + ", de la 1 a la " + prueba.repeticiones(),
                Math.max(1, Math.min(LECTURAS_POR_LINEA, prueba.repeticiones())),
                filas,
                plato != null ? nota.conRemate(NUMERO_DEL_DIBUJO) : nota,
                plato != null ? null : grafica(entradas, columnas != null && !largos, tomas != null,
                        !repetibilidad && largos),
                plato,
                columnas,
                tomas,
                largos);
    }

    /**
     * La gráfica de siempre, la estrecha de las columnas, la de 340 × 200 bajo los resultados de las tomas o la de 220
     * junto a una exactitud con números largos. La repetibilidad apilada lleva la de siempre.
     */
    private static CalibrationSheet.Grafica grafica(List<CalibrationChart.Entrada> entradas, boolean columnas,
            boolean tomas, boolean largos) {
        if (tomas) {
            return CalibrationChart.of(entradas, CalibrationSheet.Grafica.ANCHO_TOMAS,
                    CalibrationSheet.Grafica.Trazado.ALTO_TOMAS).orElse(null);
        }

        return CalibrationChart.of(entradas, columnas ? CalibrationSheet.Grafica.ANCHO_ESTRECHO
                : largos ? CalibrationSheet.Grafica.ANCHO_LARGOS : CalibrationSheet.Grafica.ANCHO).orElse(null);
    }

    /**
     * La repetibilidad con el patrón leído en cada toma: una fila por toma, con la lectura del patrón y la del equipo
     * de cada punto por su número de toma —«—» donde falta—, y los resultados con los textos de la fila de cada punto.
     * Tantas tomas como pide la prueba, también en un borrador a medias, y más si algún punto trajera más. Un punto con
     * nominal lleva una sola lectura por toma bajo «Nominal 20,0», y «—» como media del patrón.
     */
    private static CalibrationSheet.Tomas tomas(TestEvaluation prueba, List<CalibrationSheet.Fila> filas, BigDecimal d) {
        List<PointEvaluation> puntos = prueba.puntos();
        int cuantas = Math.max(prueba.repeticiones(), puntos.stream()
                .flatMap(punto -> Stream.concat(punto.lecturas().stream(), punto.lecturasPatron().stream()))
                .mapToInt(PointReading::secuencia).max().orElse(0));

        List<CalibrationSheet.Tomas.PuntoDeTomas> cabezas = new ArrayList<>();
        for (int i = 0; i < puntos.size(); i++) {
            PointEvaluation punto = puntos.get(i);
            CalibrationSheet.Fila fila = filas.get(i);
            PrintedPoint impreso = punto.impreso();
            cabezas.add(new CalibrationSheet.Tomas.PuntoDeTomas(
                    fila.punto(),
                    punto.valor() == null ? null : "Nominal " + medido(punto.valor(), d),
                    punto.valor() != null || impreso == null || impreso.mediaPatron() == null ? SIN_DATO
                            : CalibrationFormat.numero(plano(impreso.mediaPatron())),
                    fila.media(), fila.error(), fila.desviacion(), fila.incertidumbre(), fila.emp(), fila.conforme(),
                    fila.marcado(), fila.fuera()));
        }

        List<CalibrationSheet.Tomas.Toma> tomas = new ArrayList<>();
        for (int toma = 1; toma <= cuantas; toma++) {
            int numero = toma;
            tomas.add(new CalibrationSheet.Tomas.Toma(toma, puntos.stream()
                    .map(punto -> new CalibrationSheet.Tomas.Lectura(
                            punto.valor() != null ? null : deLaToma(punto.lecturasPatron(), numero, d),
                            deLaToma(punto.lecturas(), numero, d)))
                    .toList()));
        }

        return new CalibrationSheet.Tomas(cabezas, tomas);
    }

    /** Las lecturas de la toma 1 a la última, como se anotaron, con «—» donde falta una. */
    private static List<String> porNumero(List<PointReading> lecturas, int tomas, BigDecimal d) {
        List<String> todas = new ArrayList<>();
        for (int toma = 1; toma <= tomas; toma++) {
            todas.add(deLaToma(lecturas, toma, d));
        }

        return todas;
    }

    /** La lectura de esa toma como se anotó, o «—» si falta. */
    private static String deLaToma(List<PointReading> lecturas, int toma, BigDecimal d) {
        return lecturas.stream().filter(lectura -> lectura.secuencia() == toma).findFirst()
                .map(lectura -> medido(lectura.valor(), d)).orElse(SIN_DATO);
    }

    /**
     * La repetibilidad en columnas, con los textos de las filas tal cual: lo mismo que se imprimiría en renglones,
     * puesto de otra manera. Tantas filas de lectura como lecturas pide la prueba, también en un borrador a medias, y
     * más si alguna carga trajera más: no se esconde ninguna.
     */
    private static CalibrationSheet.Columnas columnas(List<CalibrationSheet.Fila> filas, int repeticiones,
            String referencia) {
        List<List<String>> porCarga = filas.stream()
                .map(fila -> fila.lecturas().stream().flatMap(List::stream).toList())
                .toList();
        int cuantas = Math.max(repeticiones, porCarga.stream().mapToInt(List::size).max().orElse(0));

        List<CalibrationSheet.Columnas.FilaDeLectura> lecturas = new ArrayList<>();
        for (int i = 0; i < cuantas; i++) {
            int indice = i;
            lecturas.add(new CalibrationSheet.Columnas.FilaDeLectura(i + 1, porCarga.stream()
                    .map(suyas -> indice < suyas.size() ? suyas.get(indice) : SIN_DATO)
                    .toList()));
        }

        return new CalibrationSheet.Columnas(filas.stream()
                .map(fila -> new CalibrationSheet.Columnas.Carga(fila.punto(), fila.referencia(), fila.tipoReferencia(),
                        fila.media(), fila.error(), fila.desviacion(), fila.incertidumbre(), fila.emp(),
                        fila.conforme(), fila.marcado(), fila.fuera()))
                .toList(), lecturas, referencia);
    }

    /** «X1», o «1 · Centro» en una prueba de posiciones. */
    private static String etiqueta(boolean posiciones, int indice, PointEvaluation punto) {
        if (!posiciones) {
            return "X" + (indice + 1);
        }

        return punto.posicion() == null ? String.valueOf(indice + 1) : (indice + 1) + " · " + punto.posicion();
    }

    /**
     * Contra qué se leyó el punto, tal como se anotó: la carga en una posición, el nominal si lo tiene, y en un punto
     * libre la lectura del patrón (V71). Es el dato, no lo que se calculó con él. Con el patrón leído en cada toma
     * (2026-12-15) no hay un dato sino diez: la media del patrón como se imprime, o «—» mientras no se calcule.
     */
    private static String referencia(TestEvaluation prueba, PointEvaluation punto, BigDecimal d) {
        if (CalibrationSnapshot.Test.POSICIONES.equals(prueba.forma())) {
            return medido(prueba.carga(), d);
        }
        if (punto.valor() != null || punto.lecturaPatron() != null) {
            return medido(punto.valor() != null ? punto.valor() : punto.lecturaPatron(), d);
        }
        PrintedPoint impreso = punto.impreso();

        return impreso == null || impreso.mediaPatron() == null ? SIN_DATO
                : CalibrationFormat.numero(plano(impreso.mediaPatron()));
    }

    /** «5 puntos · una lectura por punto», «3 puntos · 10 lecturas por punto», «una carga de 60,0 kg en 5 posiciones». */
    private static String descripcion(TestEvaluation prueba, BigDecimal d, String unidad) {
        int puntos = prueba.puntos().size();
        if (CalibrationSnapshot.Test.POSICIONES.equals(prueba.forma())) {
            return "una carga de " + conUnidad(medido(prueba.carga(), d), unidad) + " en " + puntos
                    + (puntos == 1 ? " posición" : " posiciones");
        }

        return puntos + (puntos == 1 ? " punto · " : " puntos · ")
                + (prueba.repeticiones() == 1 ? "una lectura por punto" : prueba.repeticiones() + " lecturas por punto");
    }

    /** Las tomas del patrón y del equipo de un renglón en líneas de {@code porLinea}, en su orden. */
    private static CalibrationSheet.Fila conLineasDe(CalibrationSheet.Fila fila, int porLinea) {
        return new CalibrationSheet.Fila(fila.punto(), fila.referencia(), fila.tipoReferencia(), fila.lectura(),
                enLineas(fila.lecturas().stream().flatMap(List::stream).toList(), porLinea), fila.media(), fila.error(),
                fila.desviacion(), fila.incertidumbre(), fila.emp(), fila.conforme(), fila.marcado(), fila.fuera(),
                enLineas(fila.lecturasPatron().stream().flatMap(List::stream).toList(), porLinea));
    }

    /** Las lecturas en líneas de diez como mucho, en su orden. */
    static List<List<String>> enLineas(List<String> lecturas) {
        return enLineas(lecturas, LECTURAS_POR_LINEA);
    }

    private static List<List<String>> enLineas(List<String> lecturas, int porLinea) {
        List<List<String>> lineas = new ArrayList<>();
        for (int desde = 0; desde < lecturas.size(); desde += porLinea) {
            lineas.add(lecturas.subList(desde, Math.min(desde + porLinea, lecturas.size())));
        }

        return lineas;
    }

    /** «5 de 5 conformes, ninguno con *.», con lo que falta por calcular si falta algo. */
    private static CalibrationSheet.Nota nota(List<PointEvaluation> puntos) {
        Cuenta cuenta = Cuenta.de(puntos.stream());
        boolean daga = puntos.stream().anyMatch(PointEvaluation::empInterpolado);
        if (cuenta.calculados == 0) {
            return new CalibrationSheet.Nota("Sin resultados.", false, daga);
        }
        String texto = cuenta.conformes + " de " + cuenta.calculados + " conformes, "
                + (cuenta.marcados == 0 ? "ninguno con *." : cuenta.marcados + " con *.")
                + (cuenta.faltan() == 0 ? "" : " " + cuenta.faltan() + " sin resultado.");

        return new CalibrationSheet.Nota(texto, cuenta.marcados > 0, daga);
    }

    // ---------------------------------------------------------------------------------------------- cierre

    private static CalibrationSheet.Resumen resumen(List<ParameterEvaluation> parametros) {
        List<CalibrationSheet.FilaResumen> filas = new ArrayList<>();
        for (ParameterEvaluation parametro : parametros) {
            Cuenta cuenta = Cuenta.de(List.of(parametro));
            if (cuenta.calculados == 0) {
                filas.add(new CalibrationSheet.FilaResumen(parametro.nombre(), SIN_DATO, SIN_DATO, SIN_DATO, SIN_DATO,
                        SIN_DATO));
                continue;
            }

            List<Ubicado> calculados = ubicados(parametro).stream().filter(u -> u.punto.impreso() != null).toList();
            BigDecimal mayor = calculados.stream().map(u -> u.punto.impreso().error().abs())
                    .max(BigDecimal::compareTo).orElseThrow();
            List<Ubicado> donde = calculados.stream()
                    .filter(u -> u.punto.impreso().error().abs().compareTo(mayor) == 0).toList();
            BigDecimal uMayor = calculados.stream().map(u -> u.punto.impreso().uExpandida())
                    .max(BigDecimal::compareTo).orElseThrow();

            filas.add(new CalibrationSheet.FilaResumen(
                    parametro.nombre(),
                    cuenta.conformes + " de " + cuenta.calculados,
                    String.valueOf(cuenta.marcados),
                    conUnidad(CalibrationFormat.error(plano(donde.get(0).punto.impreso().error())), parametro.unidad()),
                    donde(donde, parametro),
                    conUnidad(CalibrationFormat.incertidumbre(plano(uMayor)), parametro.unidad())));
        }

        CalibrationSheet.FilaResumen total = null;
        if (parametros.size() > 1) {
            Cuenta cuenta = Cuenta.de(parametros);
            total = new CalibrationSheet.FilaResumen("Total",
                    cuenta.calculados == 0 ? SIN_DATO : cuenta.conformes + " de " + cuenta.calculados,
                    String.valueOf(cuenta.marcados), "", "", "");
        }

        return new CalibrationSheet.Resumen(filas, total);
    }

    /** Un punto con su prueba y su lugar en ella. */
    private record Ubicado(TestEvaluation prueba, int indice, PointEvaluation punto) {
    }

    private static List<Ubicado> ubicados(ParameterEvaluation parametro) {
        List<Ubicado> todos = new ArrayList<>();
        for (TestEvaluation prueba : parametro.pruebas()) {
            for (int i = 0; i < prueba.puntos().size(); i++) {
                todos.add(new Ubicado(prueba, i, prueba.puntos().get(i)));
            }
        }

        return todos;
    }

    /**
     * Dónde está el mayor error: «Exactitud · X4, patrón 24,1 °C» en puntos libres, «Exactitud · X2» con nominal y
     * «Posiciones · Adelante der.» en las posiciones. Varios empatados se nombran juntos, por prueba.
     */
    private static String donde(List<Ubicado> donde, ParameterEvaluation parametro) {
        Map<TestEvaluation, List<Ubicado>> porPrueba = new LinkedHashMap<>();
        donde.forEach(u -> porPrueba.computeIfAbsent(u.prueba, p -> new ArrayList<>()).add(u));

        return porPrueba.entrySet().stream().map(entrada -> {
            TestEvaluation prueba = entrada.getKey();
            List<Ubicado> suyos = entrada.getValue();
            String nombre = PRUEBAS.getOrDefault(prueba.forma(), prueba.forma());
            if (CalibrationSnapshot.Test.POSICIONES.equals(prueba.forma())) {
                return nombre + " · " + enumerar(suyos.stream()
                        .map(u -> u.punto.posicion() == null ? "Posición " + (u.indice + 1) : u.punto.posicion())
                        .toList());
            }
            String puntos = nombre + " · " + enumerar(suyos.stream().map(u -> "X" + (u.indice + 1)).toList());
            if (suyos.stream().allMatch(u -> u.punto.valor() == null)) {
                return puntos + ", patrón " + conUnidad(enumerar(suyos.stream()
                        .map(u -> referencia(u.prueba, u.punto, parametro.resolucion())).toList()), parametro.unidad());
            }

            return puntos;
        }).collect(Collectors.joining("; "));
    }

    private static CalibrationSheet.Incertidumbre incertidumbre(
            CalibrationSnapshot plantilla, List<ParameterEvaluation> parametros) {
        List<CalibrationSheet.FilaIncertidumbre> filas = parametros.stream().map(parametro -> {
            CalibrationStandardCopy decide = patrones(parametro).stream().map(StandardEvaluation::copia)
                    .filter(copia -> copia.id().equals(parametro.idPatron())).findFirst().orElse(null);
            String resolucion = parametro.resolucion() == null ? SIN_DATO
                    : conUnidad(limpio(parametro.resolucion()), parametro.unidad())
                            + (parametro.resolucionEnCero() ? ", dos veces" : "");
            if (decide == null) {
                return new CalibrationSheet.FilaIncertidumbre(parametro.nombre(), SIN_DATO, SIN_DATO, SIN_DATO,
                        resolucion);
            }

            return new CalibrationSheet.FilaIncertidumbre(
                    parametro.nombre(),
                    ReportSheetComposer.unir(" · ", ReportSheetComposer.unir(" ",
                                    decide.nombre() + (patrones(parametro).size() > 1 ? " ‡" : ""), decide.marca(),
                                    decide.modelo()),
                            decide.certificado()),
                    conUnidad(limpio(decide.incertidumbre()), parametro.unidad()),
                    limpio(decide.factorCobertura()),
                    resolucion);
        }).toList();

        List<String> enCero = parametros.stream().filter(ParameterEvaluation::resolucionEnCero)
                .map(ParameterEvaluation::nombre).toList();
        String nota = enCero.isEmpty() ? null
                : enCero.size() == parametros.size() ? mayuscula(RESOLUCION_EN_CERO)
                        : "En " + enumerar(enCero) + ", " + RESOLUCION_EN_CERO;
        // Con el patrón en cada toma, la repetibilidad es la de las diferencias: lo dice si algún punto lo lleva.
        boolean porToma = parametros.stream().flatMap(p -> p.pruebas().stream()).flatMap(t -> t.puntos().stream())
                .anyMatch(punto -> !punto.lecturasPatron().isEmpty());
        String texto = CalibrationSnapshot.GUM_1.equals(plantilla.calculo()) ? (porToma ? GUM_POR_TOMA : GUM)
                : "La incertidumbre expandida U de cada resultado se calculó con " + plantilla.calculo() + ".";

        return new CalibrationSheet.Incertidumbre(texto, filas, nota);
    }

    private static CalibrationSheet.Conformidad conformidad(
            CalibrationSnapshot plantilla, List<ParameterEvaluation> parametros, Cuenta total) {
        String regla = CalibrationSnapshot.ACEPTACION_SIMPLE.equals(plantilla.reglaDecision()) ? ACEPTACION_SIMPLE
                : "Regla de decisión: " + plantilla.reglaDecision() + ".";
        String conclusion;
        // «Puntos» para todo equipo, también las cargas de una balanza: decidido por el usuario el 2026-12-11.
        if (total.calculados == 0) {
            conclusion = "no se calculó ningún punto.";
        } else if (total.conformes == total.calculados) {
            conclusion = total.calculados == 1 ? "el punto calibrado es conforme."
                    : "los " + total.calculados + " puntos calibrados son conformes.";
        } else {
            int fuera = total.calculados - total.conformes;
            conclusion = total.conformes + " de los " + total.calculados + " puntos calibrados son conformes y "
                    + fuera + (fuera == 1 ? " no lo es." : " no lo son.");
        }

        String leyenda = null;
        if (total.marcados > 0) {
            List<String> donde = new ArrayList<>();
            List<String> nombres = new ArrayList<>();
            for (ParameterEvaluation parametro : parametros) {
                int suyos = Cuenta.de(List.of(parametro)).marcados;
                if (suyos > 0) {
                    donde.add(suyos + " de " + enFrase(parametro.nombre()));
                    nombres.add(enFrase(parametro.nombre()));
                }
            }
            String puntos = total.marcados == 1 ? "1 punto" : total.marcados + " puntos";
            leyenda = LEYENDA_ASTERISCO + " Le pasa a " + puntos
                    + (nombres.size() == 1
                            ? (total.marcados == 1 ? ", de " : ", todos de ") + nombres.get(0) + "."
                            : ": " + enumerar(donde) + ".");
        }

        return new CalibrationSheet.Conformidad(regla + " Con esta regla, " + conclusion, leyenda);
    }

    // ---------------------------------------------------------------------------------------------- cuentas

    /**
     * Cuántos puntos tienen resultado, cuántos son conformes y cuántos van con *. Leer lo que la calibración dijo, no
     * calcularlo.
     */
    private static final class Cuenta {

        private int total;
        private int calculados;
        private int conformes;
        private int marcados;

        static Cuenta de(List<ParameterEvaluation> parametros) {
            return de(parametros.stream().flatMap(p -> p.pruebas().stream()).flatMap(t -> t.puntos().stream()));
        }

        static Cuenta de(Stream<PointEvaluation> puntos) {
            Cuenta cuenta = new Cuenta();
            puntos.forEach(punto -> {
                cuenta.total++;
                PrintedPoint impreso = punto.impreso();
                if (impreso != null) {
                    cuenta.calculados++;
                    cuenta.conformes += impreso.conforme() ? 1 : 0;
                    cuenta.marcados += impreso.marcado() ? 1 : 0;
                }
            });

            return cuenta;
        }

        int faltan() {
            return total - calculados;
        }

        /** «16 de 16», con lo que falta si falta algo, o «Sin lecturas». */
        String conformes() {
            if (calculados == 0) {
                return "Sin lecturas";
            }

            return conformes + " de " + calculados + (faltan() == 0 ? "" : " · " + faltan() + " sin resultado");
        }
    }

    // ---------------------------------------------------------------------------------------------- texto

    private static String plano(BigDecimal valor) {
        return valor == null ? null : valor.toPlainString();
    }

    /** «a», «a y b», «a, b y c». */
    static String enumerar(List<String> partes) {
        List<String> todas = partes.stream().filter(Objects::nonNull).toList();
        if (todas.size() <= 1) {
            return todas.isEmpty() ? "" : todas.get(0);
        }

        return String.join(", ", todas.subList(0, todas.size() - 1)) + " y " + todas.get(todas.size() - 1);
    }

    private static String enLetras(int numero) {
        return numero < NUMEROS.size() ? NUMEROS.get(numero) : String.valueOf(numero);
    }

    private static String mayuscula(String texto) {
        return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }
}

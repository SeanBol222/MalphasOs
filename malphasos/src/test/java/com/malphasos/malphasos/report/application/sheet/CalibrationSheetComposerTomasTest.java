package com.malphasos.malphasos.report.application.sheet;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Tomas;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La repetibilidad con el patrón leído en cada toma en el informe (2026-12-15, maquetas {@code Gen-TH-2} y
 * {@code Gen-TH-3}): las tomas del patrón y del equipo a la izquierda, los resultados con la media del patrón a la
 * derecha y la gráfica de 340 × 200 debajo. Cuándo sale y cuándo no: en una balanza o en termometría, con uno a tres
 * puntos y alguno libre; si no, las columnas con todos nominales, o los renglones de siempre.
 */
class CalibrationSheetComposerTomasTest {

    private static CalibrationSheet hoja(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());
    }

    private static Prueba repetibilidad(CalibrationSheet hoja, int parametro) {
        return hoja.parametros().get(parametro).pruebas().stream().filter(Prueba::repetibilidad).findFirst()
                .orElseThrow();
    }

    private static String resultado(Tomas.PuntoDeTomas punto) {
        return String.join(" | ", punto.etiqueta(), punto.mediaPatron(), punto.media(), punto.error(),
                punto.desviacion(), punto.incertidumbre(), punto.emp(), punto.conforme() + (punto.marcado() ? " *" : ""));
    }

    private static String toma(Tomas.Toma toma) {
        return toma.numero() + ": " + String.join("  ", toma.lecturas().stream()
                .map(l -> (l.patron() == null ? "" : l.patron() + " ") + l.equipo()).toList());
    }

    private static List<PointReading> numeradas(String... pares) {
        List<PointReading> lecturas = new ArrayList<>();
        for (String par : pares) {
            String[] partes = par.split("=");
            lecturas.add(new PointReading(Integer.parseInt(partes[0]), new BigDecimal(partes[1])));
        }

        return lecturas;
    }

    /** Lo mismo que la fila del punto: las tomas no calculan ni redondean nada. */
    private static void comoSusFilas(Prueba prueba) {
        for (int i = 0; i < prueba.filas().size(); i++) {
            CalibrationSheet.Fila fila = prueba.filas().get(i);
            Tomas.PuntoDeTomas punto = prueba.tomas().puntos().get(i);
            assertThat(List.of(punto.etiqueta(), punto.media(), punto.error(), punto.desviacion(),
                            punto.incertidumbre(), punto.emp(), punto.conforme()))
                    .containsExactly(fila.punto(), fila.media(), fila.error(), fila.desviacion(), fila.incertidumbre(),
                            fila.emp(), fila.conforme());
            assertThat(punto.marcado()).isEqualTo(fila.marcado());
            assertThat(punto.fuera()).isEqualTo(fila.fuera());
        }
    }

    @Test
    @DisplayName("la temperatura de la maqueta Gen-TH-2: las diez tomas con el patrón y el equipo, y los resultados con"
            + " la media del patrón")
    void temperaturaDeLaMaqueta() {
        Prueba temperatura = repetibilidad(hoja(UnaCalibracion.termohigrometroPorToma()), 0);

        assertThat(temperatura.columnas()).isNull();
        assertThat(temperatura.descripcion()).isEqualTo("3 puntos · 10 lecturas por punto");
        assertThat(temperatura.tomas().puntos()).extracting(CalibrationSheetComposerTomasTest::resultado)
                .containsExactly(
                        "X1 | 19,40 | 20,48 | +1,08 | 0,042 | ±0,31 | ±3 | Sí",
                        "X2 | 21,40 | 22,50 | +1,10 | 0,047 | ±0,31 | ±3 | Sí",
                        // La maqueta decía ±0,31: con s = 0,097, U = 2·√(0,0307² + 0,15² + 0,0289²) = 0,3116, que
                        // a dos cifras hacia arriba es 0,32.
                        "X3 | 19,80 | 20,85 | +1,05 | 0,097 | ±0,32 | ±3 | Sí");
        assertThat(temperatura.tomas().puntos()).allSatisfy(p -> assertThat(p.conPatron()).isTrue());
        assertThat(temperatura.tomas().tomas()).hasSize(10);
        assertThat(temperatura.tomas().tomas()).extracting(CalibrationSheetComposerTomasTest::toma).startsWith(
                "1: 19,4 20,5  21,4 22,5  19,8 20,9",
                "2: 19,4 20,5  21,4 22,5  19,8 20,9",
                "3: 19,4 20,5  21,5 22,5  19,8 20,9",
                "4: 19,3 20,4  21,4 22,5  19,7 20,5");
        assertThat(temperatura.nota().texto()).isEqualTo("3 de 3 conformes, ninguno con *.");
        comoSusFilas(temperatura);
    }

    @Test
    @DisplayName("la humedad de la maqueta Gen-TH-3: E y s de las diferencias, y el * donde |E| + U pasa del EMP")
    void humedadDeLaMaqueta() {
        Prueba humedad = repetibilidad(hoja(UnaCalibracion.termohigrometroPorToma()), 1);

        // La maqueta decía ±2,1, la U de la lectura única de antes: con s de las diferencias la de repetibilidad crece
        // —0,57/√10 = 0,18— y U = 2·√(0,18² + 1,0² + 0,289²) = 2,11, que a dos cifras hacia arriba es 2,2.
        assertThat(humedad.tomas().puntos()).extracting(CalibrationSheetComposerTomasTest::resultado).containsExactly(
                "X1 | 53,0 | 54,1 | +1,1 | 0,57 | ±2,2 | ±3 | Sí *",
                "X2 | 50,0 | 50,2 | +0,2 | 0,79 | ±2,2 | ±3 | Sí",
                "X3 | 48,0 | 49,0 | +1,0 | 0,47 | ±2,2 | ±3 | Sí *");
        assertThat(humedad.nota().texto()).isEqualTo("3 de 3 conformes, 2 con *.");
        assertThat(humedad.nota().asterisco()).isTrue();
        comoSusFilas(humedad);
    }

    @Test
    @DisplayName("la gráfica va bajo los resultados, de 340 × 200, con el error de cada punto")
    void laGrafica() {
        Prueba temperatura = repetibilidad(hoja(UnaCalibracion.termohigrometroPorToma()), 0);

        assertThat(temperatura.grafica().ancho()).isEqualTo(CalibrationSheet.Grafica.ANCHO_TOMAS);
        assertThat(temperatura.grafica().trazado()).isEqualTo(CalibrationSheet.Grafica.Trazado.ALTO_TOMAS);
        assertThat(temperatura.grafica().trazado().alto()).isEqualTo(200);
        assertThat(temperatura.grafica().puntos()).extracting(CalibrationSheet.Punto::etiqueta)
                .containsExactly("X1", "X2", "X3");
        // La exactitud sigue con la de siempre.
        Prueba exactitud = hoja(UnaCalibracion.termohigrometroPorToma()).parametros().get(0).pruebas().get(0);
        assertThat(exactitud.grafica().ancho()).isEqualTo(CalibrationSheet.Grafica.ANCHO);
        assertThat(exactitud.grafica().trazado()).isEqualTo(CalibrationSheet.Grafica.Trazado.BAJO);
    }

    @Test
    @DisplayName("la incertidumbre dice que en la repetibilidad entra la media de las diferencias entre el equipo y el"
            + " patrón; sin patrón por toma, la frase de siempre")
    void laFraseDeLaIncertidumbre() {
        assertThat(hoja(UnaCalibracion.termohigrometroPorToma()).incertidumbre().texto())
                .contains("y en la repetibilidad la de la media de las diferencias entre el equipo y el patrón (s / √n)")
                .doesNotContain("la media de las lecturas");
        assertThat(hoja(UnaCalibracion.bascula()).incertidumbre().texto())
                .contains("y en la repetibilidad la de la media de las lecturas (s / √n)")
                .doesNotContain("diferencias");
    }

    @Test
    @DisplayName("un borrador a medias: una toma con solo el patrón, otra con solo el equipo y un hueco llevan «—»; el"
            + " punto sin resultado, «—» en sus resultados y en la media del patrón; y siempre diez tomas")
    void borradorAMedias() {
        UnaCalibracion base = UnaCalibracion.termohigrometroPorToma().borrador();
        UUID x1 = base.plantilla().parametros().get(0).pruebas().get(1).puntos().get(0).id();
        base = base.conTomas(x1, numeradas("1=19.4", "2=19.5", "4=19.3"), numeradas("1=20.5", "3=20.4", "4=20.4"));

        Prueba temperatura = repetibilidad(hoja(base), 0);

        assertThat(temperatura.tomas().tomas()).hasSize(10);
        assertThat(temperatura.tomas().tomas().get(0).lecturas().get(0)).isEqualTo(new Tomas.Lectura("19,4", "20,5"));
        assertThat(temperatura.tomas().tomas().get(1).lecturas().get(0)).isEqualTo(new Tomas.Lectura("19,5", "—"));
        assertThat(temperatura.tomas().tomas().get(2).lecturas().get(0)).isEqualTo(new Tomas.Lectura("—", "20,4"));
        assertThat(temperatura.tomas().tomas().get(9).lecturas().get(0)).isEqualTo(new Tomas.Lectura("—", "—"));
        Tomas.PuntoDeTomas primero = temperatura.tomas().puntos().get(0);
        assertThat(List.of(primero.mediaPatron(), primero.media(), primero.error(), primero.conforme()))
                .containsOnly("—");
        assertThat(temperatura.tomas().puntos().get(1).mediaPatron()).isEqualTo("21,40");
        assertThat(temperatura.nota().texto()).isEqualTo("2 de 2 conformes, ninguno con *. 1 sin resultado.");
    }

    @Test
    @DisplayName("un patrón negativo se escribe con «−» en su toma y en su media")
    void patronNegativo() {
        UnaCalibracion base = UnaCalibracion.termohigrometroPorToma();
        UUID x1 = base.plantilla().parametros().get(0).pruebas().get(1).puntos().get(0).id();
        List<PointReading> patron = new ArrayList<>();
        List<PointReading> equipo = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            patron.add(new PointReading(i, new BigDecimal("-18.4")));
            equipo.add(new PointReading(i, new BigDecimal("-18.1")));
        }

        Prueba temperatura = repetibilidad(hoja(base.conTomas(x1, patron, equipo)), 0);

        assertThat(temperatura.tomas().tomas().get(0).lecturas().get(0)).isEqualTo(new Tomas.Lectura("−18,4", "−18,1"));
        assertThat(temperatura.tomas().puntos().get(0).mediaPatron()).isEqualTo("−18,40");
        assertThat(temperatura.tomas().puntos().get(0).error()).isEqualTo("+0,30");
    }

    @Test
    @DisplayName("un punto con nominal entre puntos libres: «Nominal 20,5», una sola lectura por toma y «—» como media"
            + " del patrón")
    void conUnNominal() {
        UnaCalibracion base = UnaCalibracion.termohigrometroPorToma();
        CalibrationSnapshot.Point primero = base.plantilla().parametros().get(0).pruebas().get(1).puntos().get(0);
        UnaCalibracion mezcla = base.conPlantilla(p -> UnaCalibracion.cambiarPruebas(p,
                CalibrationSnapshot.Test.REPETIBILIDAD, t -> new CalibrationSnapshot.Test(t.id(), t.forma(),
                        t.repeticiones(), t.carga(), t.puntos().stream()
                                .map(punto -> punto.id().equals(primero.id())
                                        ? new CalibrationSnapshot.Point(punto.id(), punto.orden(),
                                                new BigDecimal("20.5"), null, punto.emp(), false)
                                        : punto)
                                .toList()))).sinPatronPorToma(primero.id());

        Prueba temperatura = repetibilidad(hoja(mezcla), 0);

        Tomas.PuntoDeTomas nominal = temperatura.tomas().puntos().get(0);
        assertThat(nominal.nominal()).isEqualTo("Nominal 20,5");
        assertThat(nominal.conPatron()).isFalse();
        assertThat(nominal.mediaPatron()).isEqualTo("—");
        assertThat(nominal.media()).isEqualTo("20,48");
        assertThat(temperatura.tomas().tomas().get(0).lecturas().get(0)).isEqualTo(new Tomas.Lectura(null, "20,5"));
        assertThat(temperatura.tomas().puntos().get(1).nominal()).isNull();
        comoSusFilas(temperatura);
    }

    @Test
    @DisplayName("con todos los puntos nominales, termometría pone las columnas, como una balanza")
    void todosNominales() {
        Prueba repetibilidad = repetibilidad(hoja(UnaCalibracion.bascula()
                .conPlantilla(p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.TERMOMETRIA))), 0);

        assertThat(repetibilidad.tomas()).isNull();
        assertThat(repetibilidad.columnas()).isNotNull();
        assertThat(repetibilidad.grafica().ancho()).isEqualTo(CalibrationSheet.Grafica.ANCHO_ESTRECHO);
    }

    @Test
    @DisplayName("sin familia —un documento de antes del lote B—, los renglones de siempre aunque haya tomas")
    void sinFamilia() {
        Prueba repetibilidad = repetibilidad(hoja(UnaCalibracion.termohigrometroPorToma()
                .conPlantilla(p -> UnaCalibracion.enFamilia(p, null))), 0);

        assertThat(repetibilidad.tomas()).isNull();
        assertThat(repetibilidad.columnas()).isNull();
        assertThat(repetibilidad.filas()).hasSize(3);
        assertThat(repetibilidad.grafica().ancho()).isEqualTo(CalibrationSheet.Grafica.ANCHO);
    }

    @Test
    @DisplayName("con más de tres puntos, los renglones")
    void masDeTresPuntos() {
        UnaCalibracion cuatro = UnaCalibracion.termohigrometroPorToma().conPlantilla(p -> UnaCalibracion.cambiarPruebas(
                p, CalibrationSnapshot.Test.REPETIBILIDAD, t -> {
                    List<CalibrationSnapshot.Point> puntos = new ArrayList<>(t.puntos());
                    puntos.add(new CalibrationSnapshot.Point(UUID.randomUUID(), 4, null, null, new BigDecimal("3"),
                            false));
                    return new CalibrationSnapshot.Test(t.id(), t.forma(), t.repeticiones(), t.carga(), puntos);
                }));

        Prueba repetibilidad = repetibilidad(hoja(cuatro), 0);

        assertThat(repetibilidad.tomas()).isNull();
        assertThat(repetibilidad.columnas()).isNull();
        assertThat(repetibilidad.filas()).hasSize(4);
    }

    @Test
    @DisplayName("un punto con la lectura única del patrón de antes —un cerrado que se firmó así—: los renglones")
    void conLaLecturaUnicaDeAntes() {
        UnaCalibracion base = UnaCalibracion.termohigrometroPorToma();
        UUID x1 = base.plantilla().parametros().get(0).pruebas().get(1).puntos().get(0).id();
        UnaCalibracion deAntes = base.conRegistro(actual -> new com.malphasos.malphasos.report.domain.serviceReport
                .calibration.CalibrationRecord(actual.condiciones(), actual.parametros().stream()
                .map(p -> new com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord(
                        p.idParametro(), p.idUnidad(), p.resolucion(), p.patrones(), p.puntos().stream()
                        .map(punto -> punto.idPunto().equals(x1)
                                ? new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(x1,
                                        new BigDecimal("19.4"), punto.lecturas())
                                : punto)
                        .toList()))
                .toList()));

        Prueba repetibilidad = repetibilidad(hoja(deAntes), 0);

        assertThat(repetibilidad.tomas()).isNull();
        assertThat(repetibilidad.columnas()).isNull();
        assertThat(repetibilidad.filas().get(0).referencia()).isEqualTo("19,4");
    }

    @Test
    @DisplayName("lo que no cabe a lo ancho sale en renglones: lecturas de once cifras en los tres puntos")
    void loQueNoCabe() {
        UnaCalibracion base = UnaCalibracion.termohigrometroPorToma();
        UnaCalibracion anchas = base;
        for (CalibrationSnapshot.Point punto : base.plantilla().parametros().get(0).pruebas().get(1).puntos()) {
            List<PointReading> patron = new ArrayList<>();
            List<PointReading> equipo = new ArrayList<>();
            for (int i = 1; i <= 10; i++) {
                patron.add(new PointReading(i, new BigDecimal("12345.123456")));
                equipo.add(new PointReading(i, new BigDecimal("12345.123457")));
            }
            anchas = anchas.conTomas(punto.id(), patron, equipo);
        }

        Prueba repetibilidad = repetibilidad(hoja(anchas), 0);

        assertThat(repetibilidad.tomas()).isNull();
        assertThat(repetibilidad.columnas()).isNull();
        assertThat(repetibilidad.filas()).hasSize(3);
    }

    // ---------------------------------------------------------------------------------------------- en renglones

    /** El termohigrómetro de las maquetas en renglones: sin familia, como un documento de antes del lote B. */
    private static UnaCalibracion enRenglones() {
        return UnaCalibracion.termohigrometroPorToma().conPlantilla(p -> UnaCalibracion.enFamilia(p, null));
    }

    /** Las lecturas de las líneas, en su orden. */
    private static List<String> todas(List<List<String>> lineas) {
        return lineas.stream().flatMap(List::stream).toList();
    }

    @Test
    @DisplayName("en renglones nada medido se pierde: la celda lleva las tomas del patrón y las del equipo, y la"
            + " referencia es la media del patrón")
    void enRenglonesConElPatron() {
        Prueba temperatura = repetibilidad(hoja(enRenglones()), 0);

        assertThat(temperatura.tomas()).isNull();
        assertThat(temperatura.columnaReferencia()).isEqualTo("Media del patrón");
        assertThat(temperatura.columnaLecturas()).isEqualTo("Lecturas del patrón y del equipo, de la 1 a la 10");
        CalibrationSheet.Fila x1 = temperatura.filas().get(0);
        assertThat(x1.conPatronPorToma()).isTrue();
        assertThat(x1.referencia()).isEqualTo("19,40");
        assertThat(x1.tipoReferencia()).isNull();
        // Diez de «19,4» con «Patrón» y «Equipo» al lado piden 716 de 720 en Gotenberg: la estimación, que no se queda
        // corta, las reparte de cinco en cinco, parejas.
        assertThat(x1.lecturasPatron()).extracting(List::size).containsExactly(5, 5);
        assertThat(x1.lecturas()).extracting(List::size).containsExactly(5, 5);
        assertThat(todas(x1.lecturasPatron()))
                .containsExactly("19,4", "19,4", "19,4", "19,3", "19,4", "19,4", "19,5", "19,4", "19,4", "19,4");
        assertThat(todas(x1.lecturas()))
                .containsExactly("20,5", "20,5", "20,5", "20,4", "20,5", "20,4", "20,5", "20,5", "20,5", "20,5");
        assertThat(x1.desviacion()).isEqualTo("0,042");
    }

    @Test
    @DisplayName("con −80,255 y resolución 0,001 las tomas de un renglón van de cinco en cinco para caber a lo ancho")
    void enRenglonesLecturasAnchas() {
        UnaCalibracion anchas = enRenglones().conLecturasAnchas();

        CalibrationSheet.Fila x1 = repetibilidad(hoja(anchas), 0).filas().get(0);

        assertThat(x1.lecturasPatron()).extracting(List::size).containsExactly(5, 5);
        assertThat(x1.lecturas()).extracting(List::size).containsExactly(5, 5);
        assertThat(x1.lecturasPatron().get(0).get(0)).isEqualTo("−80,255");
        assertThat(x1.lecturas().get(1).get(4)).isEqualTo("−80,120");
    }

    @Test
    @DisplayName("en renglones, un punto con nominal entre los del patrón por toma sale como siempre, y la referencia dice"
            + " de qué es cada una")
    void enRenglonesConUnNominal() {
        UnaCalibracion base = enRenglones();
        CalibrationSnapshot.Point primero = base.plantilla().parametros().get(0).pruebas().get(1).puntos().get(0);
        UnaCalibracion mezcla = base.conPlantilla(p -> UnaCalibracion.cambiarPruebas(p,
                CalibrationSnapshot.Test.REPETIBILIDAD, t -> new CalibrationSnapshot.Test(t.id(), t.forma(),
                        t.repeticiones(), t.carga(), t.puntos().stream()
                                .map(punto -> punto.id().equals(primero.id())
                                        ? new CalibrationSnapshot.Point(punto.id(), punto.orden(),
                                                new BigDecimal("20.5"), null, punto.emp(), false)
                                        : punto)
                                .toList()))).sinPatronPorToma(primero.id());

        Prueba temperatura = repetibilidad(hoja(mezcla), 0);

        assertThat(temperatura.columnaReferencia()).isEqualTo("Referencia");
        assertThat(temperatura.filas()).extracting(CalibrationSheet.Fila::tipoReferencia)
                .containsExactly("nominal", "media del patrón", "media del patrón");
        assertThat(temperatura.filas()).extracting(CalibrationSheet.Fila::conPatronPorToma)
                .containsExactly(false, true, true);
        assertThat(temperatura.filas().get(0).referencia()).isEqualTo("20,5");
        assertThat(temperatura.filas().get(0).lecturasPatron()).isEmpty();
    }

    @Test
    @DisplayName("en renglones, un borrador con huecos los marca con «—» en su toma, del patrón y del equipo")
    void enRenglonesConHuecos() {
        UnaCalibracion base = enRenglones().borrador();
        UUID x1 = base.plantilla().parametros().get(0).pruebas().get(1).puntos().get(0).id();
        base = base.conTomas(x1, numeradas("1=19.4", "3=19.5"), numeradas("2=20.5", "3=20.4"));

        CalibrationSheet.Fila fila = repetibilidad(hoja(base), 0).filas().get(0);

        assertThat(todas(fila.lecturasPatron())).startsWith("19,4", "—", "19,5", "—").hasSize(10);
        assertThat(todas(fila.lecturas())).startsWith("—", "20,5", "20,4", "—").hasSize(10);
        assertThat(fila.referencia()).isEqualTo("—");
    }

    @Test
    @DisplayName("un punto sin lecturas del patrón por toma: en un borrador ya lleva los dos bloques; en un cerrado, sale"
            + " como siempre, que es como se firmó antes")
    void enRenglonesSinTomas() {
        UnaCalibracion cerrado = enRenglones();
        UUID x1 = cerrado.plantilla().parametros().get(0).pruebas().get(1).puntos().get(0).id();

        CalibrationSheet.Fila delCerrado = repetibilidad(hoja(cerrado.conTomas(x1, List.of(), List.of(
                new PointReading(1, new BigDecimal("20.5"))))), 0).filas().get(0);
        CalibrationSheet.Fila delBorrador = repetibilidad(hoja(cerrado.borrador().conTomas(x1, List.of(), List.of(
                new PointReading(1, new BigDecimal("20.5"))))), 0).filas().get(0);

        assertThat(delCerrado.conPatronPorToma()).isFalse();
        assertThat(todas(delCerrado.lecturas())).containsExactly("20,5");
        assertThat(delBorrador.conPatronPorToma()).isTrue();
        assertThat(todas(delBorrador.lecturasPatron())).containsOnly("—").hasSize(10);
    }

    @Test
    @DisplayName("los renglones de un equipo sin patrón por toma no cambian: ni bloques ni cabeceras nuevas")
    void sinPatronPorTomaIgual() {
        Prueba repetibilidad = repetibilidad(hoja(UnaCalibracion.bascula()
                .conPlantilla(p -> UnaCalibracion.enFamilia(p, null))), 0);

        assertThat(repetibilidad.columnaReferencia()).isEqualTo("Nominal");
        assertThat(repetibilidad.columnaLecturas()).isEqualTo("Lecturas del equipo, de la 1 a la 10");
        assertThat(repetibilidad.filas()).allSatisfy(f -> assertThat(f.conPatronPorToma()).isFalse());
    }
}

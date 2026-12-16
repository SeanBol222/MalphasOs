package com.malphasos.malphasos.report.application.sheet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Columnas;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Fila;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationChart;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Los números largos de una balanza (2026-12-16, maqueta {@code Gen-Balanza-2-Largos} aprobada por el usuario): cada
 * prueba decide por su cuenta si cabe en el diseño de siempre. La exactitud que no cabe junto a la gráfica de 300 lleva
 * la de 220; las posiciones que no caben junto al plato, menos relleno; y la repetibilidad en columnas que no cabe a lo
 * ancho se apila, con la gráfica de 300, en lugar de salir en renglones. Ningún texto cambia: las filas son las mismas
 * que sin familia.
 */
class CalibrationSheetComposerLongNumbersTest {

    private static CalibrationSheet hoja(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());
    }

    private static Prueba prueba(CalibrationSheet hoja, String forma) {
        String nombre = switch (forma) {
            case CalibrationSnapshot.Test.EXACTITUD -> "Exactitud";
            case CalibrationSnapshot.Test.POSICIONES -> "Posiciones";
            default -> "Repetibilidad";
        };

        return hoja.parametros().get(0).pruebas().stream().filter(p -> p.nombre().equals(nombre)).findFirst()
                .orElseThrow();
    }

    private static Prueba exactitud(CalibrationSheet hoja) {
        return prueba(hoja, CalibrationSnapshot.Test.EXACTITUD);
    }

    private static Prueba posiciones(CalibrationSheet hoja) {
        return prueba(hoja, CalibrationSnapshot.Test.POSICIONES);
    }

    private static Prueba repetibilidad(CalibrationSheet hoja) {
        return prueba(hoja, CalibrationSnapshot.Test.REPETIBILIDAD);
    }

    private static UnaCalibracion sinFamilia(UnaCalibracion calibracion) {
        return calibracion.conPlantilla(p -> UnaCalibracion.enFamilia(p, null));
    }

    private static String carga(Columnas.Carga carga) {
        return String.join(" | ", carga.etiqueta(), carga.referencia(), carga.media(), carga.error(),
                carga.desviacion(), carga.incertidumbre(), carga.emp(), carga.conforme() + (carga.marcado() ? " *" : ""));
    }

    /** Las cargas y las lecturas apiladas dicen lo mismo que las filas, que son las de sin familia: nada se recalcula. */
    private static void comoSinFamilia(UnaCalibracion calibracion) {
        CalibrationSheet con = hoja(calibracion);
        CalibrationSheet sin = hoja(sinFamilia(calibracion));
        for (String forma : List.of(CalibrationSnapshot.Test.EXACTITUD, CalibrationSnapshot.Test.POSICIONES,
                CalibrationSnapshot.Test.REPETIBILIDAD)) {
            Prueba suya = prueba(con, forma);
            Prueba generica = prueba(sin, forma);
            if (suya.plato() == null) {
                assertThat(suya.filas()).as(forma).isEqualTo(generica.filas());
            } else {
                // Con el plato, el punto es solo el nombre de la posición: lo demás, igual.
                assertThat(suya.filas()).extracting(Fila::referencia, Fila::lectura, Fila::error, Fila::incertidumbre,
                        Fila::emp, Fila::conforme).isEqualTo(generica.filas().stream().map(f -> org.assertj.core.groups
                                .Tuple.tuple(f.referencia(), f.lectura(), f.error(), f.incertidumbre(), f.emp(),
                                        f.conforme())).toList());
            }
        }
        Prueba apilada = repetibilidad(con);
        for (int i = 0; i < apilada.filas().size(); i++) {
            Fila fila = apilada.filas().get(i);
            assertThat(apilada.columnas().cargas().get(i)).isEqualTo(new Columnas.Carga(fila.punto(),
                    fila.referencia(), fila.tipoReferencia(), fila.media(), fila.error(), fila.desviacion(),
                    fila.incertidumbre(), fila.emp(), fila.conforme(), fila.marcado(), fila.fuera()));
            List<String> suyas = fila.lecturas().stream().flatMap(List::stream).toList();
            for (int j = 0; j < apilada.columnas().lecturas().size(); j++) {
                assertThat(apilada.columnas().lecturas().get(j).valores().get(i))
                        .isEqualTo(j < suyas.size() ? suyas.get(j) : "—");
            }
        }
    }

    @Test
    @DisplayName("la maqueta, 0,00001 g hasta 220 g: la exactitud con la gráfica de 220, las posiciones caben junto al"
            + " plato como hoy, y la repetibilidad apilada con la gráfica de 300 y su leyenda entera")
    void laMaqueta() {
        CalibrationSheet hoja = hoja(UnaCalibracion.cincoDecimales());

        Prueba exactitud = exactitud(hoja);
        assertThat(exactitud.largos()).isTrue();
        assertThat(exactitud.grafica().ancho()).isEqualTo(CalibrationSheet.Grafica.ANCHO_LARGOS).isEqualTo(220);
        assertThat(exactitud.grafica().leyenda()).isEqualTo(CalibrationChart.LEYENDA_ESTRECHA);
        assertThat(exactitud.filas()).extracting(Fila::lectura).containsExactly(
                "20,00001", "49,99999", "100,00002", "199,99998", "220,00003");

        Prueba posiciones = posiciones(hoja);
        assertThat(posiciones.largos()).isFalse();
        assertThat(posiciones.plato()).isNotNull();

        Prueba repetibilidad = repetibilidad(hoja);
        assertThat(repetibilidad.largos()).isTrue();
        assertThat(repetibilidad.columnas()).isNotNull();
        assertThat(repetibilidad.tomas()).isNull();
        assertThat(repetibilidad.grafica().ancho()).isEqualTo(300);
        assertThat(repetibilidad.grafica().leyenda()).isEqualTo(CalibrationChart.LEYENDA);
        assertThat(repetibilidad.columnas().referencia()).isNull();
        assertThat(repetibilidad.columnas().lecturas()).hasSize(10);
        assertThat(repetibilidad.columnas().lecturas().get(0).valores())
                .containsExactly("99,99996", "199,99996", "219,99996");
        assertThat(repetibilidad.columnas().cargas()).extracting(CalibrationSheetComposerLongNumbersTest::carga)
                .containsExactly(
                        "X1 | 100,00000 | 100,000005 | +0,000005 | 0,000030 | ±0,000025 | ±0,0001 | Sí",
                        "X2 | 200,00000 | 200,000005 | +0,000005 | 0,000030 | ±0,000025 | ±0,0001 | Sí",
                        "X3 | 220,00000 | 220,000005 | +0,000005 | 0,000030 | ±0,000025 | ±0,0001 | Sí");
        assertThat(repetibilidad.nota().texto()).isEqualTo("3 de 3 conformes, ninguno con *.");
        comoSinFamilia(UnaCalibracion.cincoDecimales());
    }

    @Test
    @DisplayName("0,0001 g hasta 3200 g: la exactitud con la de 220, las posiciones como hoy, la repetibilidad apilada")
    void cuatroDecimales() {
        CalibrationSheet hoja = hoja(UnaCalibracion.cuatroDecimalesHasta3200());

        assertThat(exactitud(hoja).largos()).isTrue();
        assertThat(exactitud(hoja).grafica().ancho()).isEqualTo(220);
        assertThat(posiciones(hoja).largos()).isFalse();
        assertThat(repetibilidad(hoja).largos()).isTrue();
        assertThat(repetibilidad(hoja).grafica().ancho()).isEqualTo(300);
        comoSinFamilia(UnaCalibracion.cuatroDecimalesHasta3200());
    }

    @Test
    @DisplayName("0,000001 g: también las posiciones van con menos relleno, con el plato y sin gráfica")
    void seisDecimales() {
        CalibrationSheet hoja = hoja(UnaCalibracion.seisDecimales());

        assertThat(exactitud(hoja).largos()).isTrue();
        assertThat(posiciones(hoja).largos()).isTrue();
        assertThat(posiciones(hoja).plato()).isNotNull();
        assertThat(posiciones(hoja).grafica()).isNull();
        assertThat(repetibilidad(hoja).largos()).isTrue();
        assertThat(repetibilidad(hoja).columnas().cargas()).extracting(Columnas.Carga::media)
                .containsExactly("500,0000005", "800,0000005", "1000,0000005");
        comoSinFamilia(UnaCalibracion.seisDecimales());
    }

    @Test
    @DisplayName("lo que hoy cabe no cambia: la báscula de la maqueta, la analítica de 0,0001 g hasta 200 g, la de"
            + " 0,01 g hasta 5000 g y termometría, sin ninguna prueba con números largos")
    void loQueCabe() {
        for (UnaCalibracion calibracion : List.of(UnaCalibracion.bascula(), UnaCalibracion.bascula().borrador(),
                UnaCalibracion.analitica(), UnaCalibracion.analitica().borrador(), UnaCalibracion.deCincoKilos(),
                UnaCalibracion.termohigrometro().conPlantilla(p -> UnaCalibracion.enFamilia(p, "TERMOMETRIA")),
                UnaCalibracion.termohigrometroPorToma())) {
            CalibrationSheet hoja = hoja(calibracion);
            assertThat(hoja.parametros()).flatExtracting(CalibrationSheet.Parametro::pruebas)
                    .allSatisfy(p -> assertThat(p.largos()).as(p.nombre()).isFalse());
        }
        assertThat(exactitud(hoja(UnaCalibracion.analitica())).grafica().ancho()).isEqualTo(300);
        assertThat(repetibilidad(hoja(UnaCalibracion.deCincoKilos())).grafica().ancho()).isEqualTo(200);
    }

    @Test
    @DisplayName("sin familia, los mismos números salen como hoy: ninguna prueba con números largos, la repetibilidad en"
            + " renglones")
    void sinFamiliaComoHoy() {
        CalibrationSheet hoja = hoja(sinFamilia(UnaCalibracion.seisDecimales()));

        assertThat(hoja.parametros()).flatExtracting(CalibrationSheet.Parametro::pruebas)
                .allSatisfy(p -> assertThat(p.largos()).isFalse());
        assertThat(repetibilidad(hoja).columnas()).isNull();
        assertThat(exactitud(hoja).grafica().ancho()).isEqualTo(300);
    }

    @Test
    @DisplayName("termometría también tiene diseño propio: la exactitud larga va con la de 220 y la repetibilidad en"
            + " columnas se apila")
    void termometria() {
        CalibrationSheet hoja = hoja(UnaCalibracion.cincoDecimales()
                .conPlantilla(p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.TERMOMETRIA)));

        assertThat(exactitud(hoja).largos()).isTrue();
        assertThat(exactitud(hoja).grafica().ancho()).isEqualTo(220);
        // Sin plato, que es de las balanzas: las posiciones van junto a su gráfica, que también es la de 220.
        assertThat(posiciones(hoja).plato()).isNull();
        assertThat(posiciones(hoja).largos()).isTrue();
        assertThat(posiciones(hoja).grafica().ancho()).isEqualTo(220);
        assertThat(repetibilidad(hoja).largos()).isTrue();
        assertThat(repetibilidad(hoja).columnas()).isNotNull();
    }

    @Test
    @DisplayName("posiciones de una balanza que no se dejan situar, con números largos: sin plato y con la gráfica de"
            + " 220, como la exactitud")
    void posicionesSinPlato() {
        CalibrationSheet hoja = hoja(UnaCalibracion.seisDecimales(
                List.of("Centro", "Esquina", "Atrás, izquierda", "Atrás, derecha", "Adelante, derecha")));

        assertThat(posiciones(hoja).plato()).isNull();
        assertThat(posiciones(hoja).largos()).isTrue();
        assertThat(posiciones(hoja).grafica().ancho()).isEqualTo(220);
    }

    /** Una balanza de 0,000001 g con tantas cargas de tantas lecturas en su repetibilidad. */
    private static UnaCalibracion cargas(int cuantas, int lecturas) {
        List<String> nominales = List.of("500.000000", "800.000000", "1000.000000").subList(0, cuantas);
        return UnaCalibracion.balanzaEnGramos("0.000001", "0.0000015", "0.00001",
                List.of("100.000000", "200.000000", "500.000000", "800.000000", "1000.000000"),
                List.of("100.000001", "199.999999", "500.000002", "799.999998", "1000.000003"),
                "500.000000", UnaCalibracion.POSICIONES_INICIALES,
                List.of("500.000001", "499.999999", "500.000003", "499.999997", "500.000000"), nominales,
                nominales.stream().map(n -> UnaCalibracion.alrededor(n, "0.000001", lecturas)).toList());
    }

    @Test
    @DisplayName("con una y dos cargas de seis decimales las columnas caben a lo ancho; con tres se apilan, una fila de"
            + " resultados por carga, con cinco y con diez lecturas")
    void unaDosYTresCargas() {
        for (int lecturas : new int[] {5, 10}) {
            Prueba una = repetibilidad(hoja(cargas(1, lecturas)));
            Prueba dos = repetibilidad(hoja(cargas(2, lecturas)));
            Prueba tres = repetibilidad(hoja(cargas(3, lecturas)));

            assertThat(una.largos()).as("una carga, %d lecturas", lecturas).isFalse();
            assertThat(una.columnas().cargas()).hasSize(1);
            assertThat(una.grafica().ancho()).isEqualTo(200);
            assertThat(dos.largos()).as("dos cargas, %d lecturas", lecturas).isFalse();
            assertThat(dos.columnas().cargas()).hasSize(2);
            assertThat(tres.largos()).as("tres cargas, %d lecturas", lecturas).isTrue();
            assertThat(tres.columnas().cargas()).hasSize(3);
            assertThat(tres.columnas().lecturas()).hasSize(lecturas);
            assertThat(tres.grafica().ancho()).isEqualTo(300);
            assertThat(tres.descripcion()).isEqualTo("3 puntos · " + lecturas + " lecturas por punto");
        }
    }

    @Test
    @DisplayName("un punto no conforme y uno con *: «No» y fuera, «Sí» marcado, como en su fila, y la nota lo cuenta")
    void noConformeYAsterisco() {
        UnaCalibracion base = UnaCalibracion.cincoDecimales();
        String[] lejos = new String[10];
        Arrays.fill(lejos, "200.00020");
        String[] alBorde = new String[10];
        Arrays.fill(alBorde, "220.00009");
        base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 1), lejos);
        base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 2), alBorde);

        Prueba repetibilidad = repetibilidad(hoja(base));

        assertThat(repetibilidad.largos()).isTrue();
        assertThat(repetibilidad.columnas().cargas().get(1)).extracting(Columnas.Carga::conforme,
                Columnas.Carga::fuera, Columnas.Carga::marcado).containsExactly("No", true, false);
        assertThat(repetibilidad.columnas().cargas().get(2)).extracting(Columnas.Carga::conforme,
                Columnas.Carga::fuera, Columnas.Carga::marcado).containsExactly("Sí", false, true);
        assertThat(repetibilidad.nota().texto()).isEqualTo("2 de 3 conformes, 1 con *.");
        assertThat(repetibilidad.nota().asterisco()).isTrue();
        assertThat(repetibilidad.grafica().puntos().get(1).fuera()).isTrue();
    }

    @Test
    @DisplayName("un borrador sin ninguna lectura de repetibilidad: apilada, con rayas y sin gráfica; la exactitud sin"
            + " lecturas cabe y sale como hoy")
    void borradorSinLecturas() {
        UnaCalibracion base = UnaCalibracion.seisDecimales().borrador();
        for (int i = 0; i < 3; i++) {
            base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, i));
        }
        for (int i = 0; i < 5; i++) {
            base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.EXACTITUD, i));
        }

        CalibrationSheet hoja = hoja(base);
        Prueba repetibilidad = repetibilidad(hoja);

        assertThat(repetibilidad.largos()).isTrue();
        assertThat(repetibilidad.grafica()).isNull();
        assertThat(repetibilidad.columnas().lecturas()).hasSize(10).allSatisfy(
                l -> assertThat(l.valores()).containsExactly("—", "—", "—"));
        assertThat(repetibilidad.columnas().cargas()).allSatisfy(c -> {
            assertThat(c.media()).isEqualTo("—");
            assertThat(c.incertidumbre()).isEqualTo("—");
            assertThat(c.conforme()).isEqualTo("—");
        });
        assertThat(repetibilidad.nota().texto()).isEqualTo("Sin resultados.");
        assertThat(exactitud(hoja).largos()).isFalse();
        assertThat(exactitud(hoja).grafica()).isNull();
    }

    @Test
    @DisplayName("un borrador a medias: las lecturas que hay, rayas en las que faltan, y la gráfica con lo calculado")
    void borradorAMedias() {
        UnaCalibracion base = UnaCalibracion.seisDecimales().borrador();
        base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 1), "800.000001", "800.000002");
        base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 2));

        Prueba repetibilidad = repetibilidad(hoja(base));

        assertThat(repetibilidad.largos()).isTrue();
        assertThat(repetibilidad.columnas().lecturas()).hasSize(10);
        assertThat(repetibilidad.columnas().lecturas().get(1).valores())
                .containsExactly("499,999997", "800,000002", "—");
        assertThat(repetibilidad.columnas().lecturas().get(5).valores()).containsExactly("500,000001", "—", "—");
        assertThat(repetibilidad.columnas().cargas().get(2).media()).isEqualTo("—");
        assertThat(repetibilidad.grafica()).isNotNull();
        assertThat(repetibilidad.grafica().ancho()).isEqualTo(300);
    }

    @Test
    @DisplayName("una prueba con números largos nunca lleva tomas ni va en renglones")
    void soloEnColumnas() {
        Prueba apilada = repetibilidad(hoja(UnaCalibracion.cincoDecimales()));

        assertThatThrownBy(() -> new Prueba(apilada.nombre(), apilada.descripcion(), true, apilada.columnaPunto(),
                apilada.columnaReferencia(), apilada.columnaLecturas(), apilada.columnasLectura(), apilada.filas(),
                apilada.nota(), apilada.grafica(), null, null, null, true))
                .isInstanceOf(IllegalArgumentException.class);
        // La forma de antes, sin la marca, nace sin números largos.
        assertThat(new Prueba(apilada.nombre(), apilada.descripcion(), true, apilada.columnaPunto(),
                apilada.columnaReferencia(), apilada.columnaLecturas(), apilada.columnasLectura(), apilada.filas(),
                apilada.nota(), apilada.grafica(), null, apilada.columnas()).largos()).isFalse();
    }
    // ------------------------------------------------------------------------------------------- QA, 2026-12-16

    /** La misma calibración con el EMP de la exactitud calculado por interpolación: «±0,001 †». */
    private static UnaCalibracion conDagaEnLaExactitud(UnaCalibracion calibracion) {
        return calibracion.conPlantilla(plantilla -> UnaCalibracion.cambiarPruebas(plantilla,
                CalibrationSnapshot.Test.EXACTITUD, prueba -> new CalibrationSnapshot.Test(prueba.id(), prueba.forma(),
                        prueba.repeticiones(), prueba.carga(), prueba.puntos().stream()
                                .map(p -> new CalibrationSnapshot.Point(p.id(), p.orden(), p.valor(), p.posicion(),
                                        p.emp(), true))
                                .toList())));
    }

    @Test
    @DisplayName("QA: la «†» del EMP interpolado cuenta en la estimación: la analítica de 0,0001 g, que cabe por poco, con"
            + " la «†» ya no cabe y va con la gráfica de 220, sin cambiar ningún texto")
    void dagaEnsancha() {
        Prueba sin = exactitud(hoja(UnaCalibracion.analitica()));
        Prueba con = exactitud(hoja(conDagaEnLaExactitud(UnaCalibracion.analitica())));

        assertThat(sin.largos()).isFalse();
        assertThat(con.largos()).isTrue();
        assertThat(con.grafica().ancho()).isEqualTo(CalibrationSheet.Grafica.ANCHO_LARGOS);
        assertThat(con.filas()).extracting(Fila::emp).containsOnly("±0,001 †");
        assertThat(con.filas()).extracting(Fila::lectura).isEqualTo(sin.filas().stream().map(Fila::lectura).toList());
    }

    @Test
    @DisplayName("QA: la marca de los números largos nunca va con las tomas, y sí con una exactitud o unas posiciones sin"
            + " columnas")
    void invarianteConTomas() {
        Prueba tomas = hoja(UnaCalibracion.termohigrometroPorToma()).parametros().stream()
                .flatMap(p -> p.pruebas().stream()).filter(p -> p.tomas() != null).findFirst().orElseThrow();

        assertThatThrownBy(() -> new Prueba(tomas.nombre(), tomas.descripcion(), true, tomas.columnaPunto(),
                tomas.columnaReferencia(), tomas.columnaLecturas(), tomas.columnasLectura(), tomas.filas(),
                tomas.nota(), tomas.grafica(), null, null, tomas.tomas(), true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new Prueba(tomas.nombre(), tomas.descripcion(), true, tomas.columnaPunto(),
                tomas.columnaReferencia(), tomas.columnaLecturas(), tomas.columnasLectura(), tomas.filas(),
                tomas.nota(), tomas.grafica(), null, null, tomas.tomas(), false).tomas()).isNotNull();

        Prueba exactitud = exactitud(hoja(UnaCalibracion.seisDecimales()));
        Prueba posiciones = posiciones(hoja(UnaCalibracion.seisDecimales()));
        assertThat(exactitud.largos()).isTrue();
        assertThat(exactitud.columnas()).isNull();
        assertThat(posiciones.largos()).isTrue();
        assertThat(posiciones.columnas()).isNull();
    }
}

package com.malphasos.malphasos.report.application.sheet;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Fila;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationChart;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Los números largos de una balanza (2026-12-16, maqueta {@code Gen-Balanza-2-Largos} aprobada por el usuario): cada
 * prueba decide por su cuenta si cabe en el diseño de siempre. La exactitud que no cabe junto a la gráfica de 300 lleva
 * la de 220, y las posiciones que no caben junto al plato, menos relleno. Ningún texto cambia: las filas son las mismas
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

    /** La exactitud y las posiciones dicen lo mismo que sin familia: nada se recalcula. */
    private static void comoSinFamilia(UnaCalibracion calibracion) {
        CalibrationSheet con = hoja(calibracion);
        CalibrationSheet sin = hoja(sinFamilia(calibracion));
        for (String forma : List.of(CalibrationSnapshot.Test.EXACTITUD, CalibrationSnapshot.Test.POSICIONES)) {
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
    }

    @Test
    @DisplayName("la maqueta, 0,00001 g hasta 220 g: la exactitud con la gráfica de 220, las posiciones caben junto al"
            + " plato como hoy")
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

        comoSinFamilia(UnaCalibracion.cincoDecimales());
    }

    @Test
    @DisplayName("0,0001 g hasta 3200 g: la exactitud con la de 220 y las posiciones como hoy")
    void cuatroDecimales() {
        CalibrationSheet hoja = hoja(UnaCalibracion.cuatroDecimalesHasta3200());

        assertThat(exactitud(hoja).largos()).isTrue();
        assertThat(exactitud(hoja).grafica().ancho()).isEqualTo(220);
        assertThat(posiciones(hoja).largos()).isFalse();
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
    @DisplayName("sin familia, los mismos números salen como hoy: ninguna prueba con números largos")
    void sinFamiliaComoHoy() {
        CalibrationSheet hoja = hoja(sinFamilia(UnaCalibracion.seisDecimales()));

        assertThat(hoja.parametros()).flatExtracting(CalibrationSheet.Parametro::pruebas)
                .allSatisfy(p -> assertThat(p.largos()).isFalse());
        assertThat(exactitud(hoja).grafica().ancho()).isEqualTo(300);
    }

    @Test
    @DisplayName("termometría también tiene diseño propio: la exactitud larga va con la de 220")
    void termometria() {
        CalibrationSheet hoja = hoja(UnaCalibracion.cincoDecimales()
                .conPlantilla(p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.TERMOMETRIA)));

        assertThat(exactitud(hoja).largos()).isTrue();
        assertThat(exactitud(hoja).grafica().ancho()).isEqualTo(220);
        // Sin plato, que es de las balanzas: las posiciones van junto a su gráfica, que también es la de 220.
        assertThat(posiciones(hoja).plato()).isNull();
        assertThat(posiciones(hoja).largos()).isTrue();
        assertThat(posiciones(hoja).grafica().ancho()).isEqualTo(220);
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

}

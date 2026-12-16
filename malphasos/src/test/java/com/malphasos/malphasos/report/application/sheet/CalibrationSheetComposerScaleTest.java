package com.malphasos.malphasos.report.application.sheet;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Fila;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * El informe de la familia de las balanzas (lote B, 2026-12-15, maqueta {@code Gen-Balanza-2-Rep-A}): el plato en las
 * posiciones. La familia sale de la plantilla de la calibración —la congelada en un cerrado, la de hoy en un
 * borrador—, y sin ella, o con otra, el informe es el genérico de siempre.
 */
class CalibrationSheetComposerScaleTest {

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

    private static String fila(Fila fila) {
        return String.join(" | ", fila.punto(), fila.referencia(), fila.lectura(), fila.error(), fila.incertidumbre(),
                fila.emp(), fila.conforme() + (fila.marcado() ? " *" : ""));
    }

    @Nested
    @DisplayName("Las posiciones con el plato")
    class Plato {

        @Test
        @DisplayName("la báscula de la maqueta: el plato en lugar de la gráfica, la descripción «del plato», el nombre"
                + " sin el número y la nota que remite al dibujo")
        void laBasculaDeLaMaqueta() {
            Prueba posiciones = prueba(hoja(UnaCalibracion.bascula()), CalibrationSnapshot.Test.POSICIONES);

            assertThat(posiciones.plato()).isNotNull();
            assertThat(posiciones.grafica()).isNull();
            assertThat(posiciones.descripcion()).isEqualTo("una carga de 60,0 kg en 5 posiciones del plato");
            assertThat(posiciones.columnaPunto()).isEqualTo("Posición");
            assertThat(posiciones.columnaReferencia()).isEqualTo("Carga");
            assertThat(posiciones.filas()).extracting(CalibrationSheetComposerScaleTest::fila).containsExactly(
                    "Centro | 60,0 | 60,0 | 0,000 | ±0,083 | ±1 | Sí",
                    "Adelante, izquierda | 60,0 | 60,0 | 0,000 | ±0,083 | ±1 | Sí",
                    "Atrás, izquierda | 60,0 | 60,0 | 0,000 | ±0,083 | ±1 | Sí",
                    "Atrás, derecha | 60,0 | 60,0 | 0,000 | ±0,083 | ±1 | Sí",
                    "Adelante, derecha | 60,0 | 59,9 | −0,100 | ±0,083 | ±1 | Sí");
            assertThat(posiciones.plato().marcas()).extracting(CalibrationSheet.Plato.Marca::numero)
                    .containsExactly(1, 2, 3, 4, 5);
            assertThat(posiciones.plato().descripcion()).startsWith(
                    "Plato de la balanza visto desde arriba, con 5 posiciones numeradas: 1, centro; 2, adelante,");
            assertThat(posiciones.nota().texto()).isEqualTo("5 de 5 conformes, ninguno con *.");
            assertThat(posiciones.nota().remate()).isEqualTo("El número de cada fila es el del dibujo.");
        }

        @Test
        @DisplayName("la exactitud de una balanza sale igual que en cualquier equipo, con su gráfica")
        void laExactitudIgual() {
            Prueba deBalanzas = prueba(hoja(UnaCalibracion.bascula()), CalibrationSnapshot.Test.EXACTITUD);
            Prueba generica = prueba(hoja(UnaCalibracion.bascula().conPlantilla(
                    p -> UnaCalibracion.enFamilia(p, null))), CalibrationSnapshot.Test.EXACTITUD);

            assertThat(deBalanzas).isEqualTo(generica);
            assertThat(deBalanzas.grafica()).isNotNull();
            assertThat(deBalanzas.plato()).isNull();
        }

        @Test
        @DisplayName("una posición que no se deja situar: la prueba sale como hoy, tabla y gráfica, sin dibujo")
        void unaQueNoSeSitua() {
            UnaCalibracion base = UnaCalibracion.bascula().conPlantilla(p -> UnaCalibracion.conPosiciones(p,
                    List.of("Centro", "Adelante, izquierda", "Esquina", "Atrás, derecha", "Adelante, derecha")));

            Prueba posiciones = prueba(hoja(base), CalibrationSnapshot.Test.POSICIONES);

            assertThat(posiciones.plato()).isNull();
            assertThat(posiciones.grafica()).isNotNull();
            assertThat(posiciones.descripcion()).isEqualTo("una carga de 60,0 kg en 5 posiciones");
            assertThat(posiciones.filas().get(2).punto()).isEqualTo("3 · Esquina");
            assertThat(posiciones.nota().remate()).isNull();
        }

        @Test
        @DisplayName("dos posiciones en el mismo sitio —las abreviadas de la balanza genérica—: sin dibujo")
        void dosEnElMismoSitio() {
            UnaCalibracion base = UnaCalibracion.balanza().conPlantilla(
                    p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.BALANZAS));

            Prueba posiciones = prueba(hoja(base), CalibrationSnapshot.Test.POSICIONES);

            assertThat(posiciones.plato()).isNull();
            assertThat(posiciones.grafica()).isNotNull();
            assertThat(posiciones.filas().get(1).punto()).isEqualTo("2 · Adelante izq.");
        }

        @Test
        @DisplayName("una posición no conforme: el plato no cambia, la tabla dice «No» como siempre")
        void noConforme() {
            UnaCalibracion bascula = UnaCalibracion.bascula();
            UnaCalibracion base = bascula.conLecturas(bascula.idPunto(CalibrationSnapshot.Test.POSICIONES, 4), "61.5");

            Prueba posiciones = prueba(hoja(base), CalibrationSnapshot.Test.POSICIONES);

            assertThat(posiciones.plato()).isEqualTo(
                    prueba(hoja(UnaCalibracion.bascula()), CalibrationSnapshot.Test.POSICIONES).plato());
            assertThat(posiciones.filas().get(4)).extracting(Fila::conforme, Fila::fuera).containsExactly("No", true);
            assertThat(posiciones.nota().texto()).isEqualTo("4 de 5 conformes, ninguno con *.");
            assertThat(posiciones.nota().remate()).isEqualTo("El número de cada fila es el del dibujo.");
        }

        @Test
        @DisplayName("un borrador sin lecturas en las posiciones también lleva el plato, con rayas en la tabla")
        void borradorSinLecturas() {
            UnaCalibracion base = UnaCalibracion.bascula().borrador();
            for (int i = 0; i < 5; i++) {
                base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.POSICIONES, i));
            }

            Prueba posiciones = prueba(hoja(base), CalibrationSnapshot.Test.POSICIONES);

            assertThat(posiciones.plato()).isNotNull();
            assertThat(posiciones.grafica()).isNull();
            assertThat(posiciones.filas()).allSatisfy(f -> assertThat(f.lectura()).isEqualTo("—"));
            assertThat(posiciones.nota().texto()).isEqualTo("Sin resultados.");
        }
    }

    @Nested
    @DisplayName("Qué diseño sale")
    class Diseno {

        @Test
        @DisplayName("un documento congelado sin familia —antes del lote B— sale con el diseño genérico")
        void sinFamilia() {
            CalibrationSheet hoja = hoja(UnaCalibracion.bascula().conPlantilla(p -> UnaCalibracion.enFamilia(p, null)));

            Prueba posiciones = prueba(hoja, CalibrationSnapshot.Test.POSICIONES);
            assertThat(posiciones.plato()).isNull();
            assertThat(posiciones.grafica()).isNotNull();
            assertThat(posiciones.filas().get(0).punto()).isEqualTo("1 · Centro");
            assertThat(posiciones.descripcion()).isEqualTo("una carga de 60,0 kg en 5 posiciones");
        }

        @Test
        @DisplayName("una familia que el código no conoce sale con el diseño genérico")
        void familiaDesconocida() {
            CalibrationSheet hoja = hoja(UnaCalibracion.bascula().conPlantilla(
                    p -> UnaCalibracion.enFamilia(p, "MICROPIPETAS")));

            assertThat(prueba(hoja, CalibrationSnapshot.Test.POSICIONES).plato()).isNull();
        }

        @Test
        @DisplayName("termometría sale con el diseño genérico, igual que sin familia")
        void termometria() {
            CalibrationSheet conFamilia = hoja(UnaCalibracion.termohigrometro().conPlantilla(
                    p -> UnaCalibracion.enFamilia(p, "TERMOMETRIA")));
            CalibrationSheet sinFamilia = hoja(UnaCalibracion.termohigrometro());

            assertThat(conFamilia).isEqualTo(sinFamilia);
        }

        @Test
        @DisplayName("un borrador toma la familia de la calibración de hoy")
        void borrador() {
            CalibrationSheet hoja = hoja(UnaCalibracion.bascula().borrador());

            assertThat(prueba(hoja, CalibrationSnapshot.Test.POSICIONES).plato()).isNotNull();
        }
    }
}

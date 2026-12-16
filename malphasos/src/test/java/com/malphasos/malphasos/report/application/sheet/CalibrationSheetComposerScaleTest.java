package com.malphasos.malphasos.report.application.sheet;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Columnas;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Fila;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * El informe de la familia de las balanzas (lote B, 2026-12-15, maqueta {@code Gen-Balanza-2-Rep-A}): el plato en las
 * posiciones y la repetibilidad de hasta tres cargas en columnas. La familia sale de la plantilla de la calibración —la congelada en un cerrado, la de hoy en un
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

    /** Las cargas de unas columnas como se leen: etiqueta, referencia, media, E, s, U, EMP y conforme. */
    private static String carga(Columnas.Carga carga) {
        return String.join(" | ", carga.etiqueta(), carga.referencia(), carga.media(), carga.error(),
                carga.desviacion(), carga.incertidumbre(), carga.emp(), carga.conforme() + (carga.marcado() ? " *" : ""));
    }

    /** Cada carga dice lo mismo que su fila: los textos salen de las mismas funciones, sin recalcular nada. */
    private static void comoSusFilas(Prueba prueba) {
        assertThat(prueba.columnas().cargas()).hasSameSizeAs(prueba.filas());
        for (int i = 0; i < prueba.filas().size(); i++) {
            Fila fila = prueba.filas().get(i);
            Columnas.Carga carga = prueba.columnas().cargas().get(i);
            assertThat(carga).isEqualTo(new Columnas.Carga(fila.punto(), fila.referencia(), fila.tipoReferencia(),
                    fila.media(), fila.error(), fila.desviacion(), fila.incertidumbre(), fila.emp(), fila.conforme(),
                    fila.marcado(), fila.fuera()));
            List<String> suyas = fila.lecturas().stream().flatMap(List::stream).toList();
            for (int j = 0; j < prueba.columnas().lecturas().size(); j++) {
                assertThat(prueba.columnas().lecturas().get(j).valores().get(i))
                        .isEqualTo(j < suyas.size() ? suyas.get(j) : "—");
            }
        }
    }

    /** Una repetibilidad de tantos puntos con nominal, de diez lecturas, en una calibración de balanzas. */
    private static UnaCalibracion repetibilidadDeBalanza(int cargas) {
        return UnaCalibracion.repetibilidad(cargas, 10)
                .conPlantilla(p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.BALANZAS));
    }

    @Nested
    @DisplayName("La repetibilidad en columnas")
    class EnColumnas {

        @Test
        @DisplayName("la báscula de la maqueta: tres cargas en columnas, diez filas de lectura, la gráfica de 200")
        void laBasculaDeLaMaqueta() {
            Prueba repetibilidad = prueba(hoja(UnaCalibracion.bascula()), CalibrationSnapshot.Test.REPETIBILIDAD);

            Columnas columnas = repetibilidad.columnas();
            assertThat(columnas).isNotNull();
            assertThat(repetibilidad.plato()).isNull();
            assertThat(columnas.cargas()).extracting(CalibrationSheetComposerScaleTest::carga).containsExactly(
                    "X1 | 40,0 | 40,000 | 0,000 | 0,000 | ±0,083 | ±1 | Sí",
                    "X2 | 80,0 | 80,000 | 0,000 | 0,000 | ±0,083 | ±1 | Sí",
                    "X3 | 120,0 | 120,000 | 0,000 | 0,000 | ±0,083 | ±1 | Sí");
            assertThat(columnas.cargas()).allSatisfy(c -> assertThat(c.tipoReferencia()).isNull());
            // Con nominales, como en la maqueta: nada bajo «Lectura» ni «Resultado».
            assertThat(columnas.referencia()).isNull();
            assertThat(columnas.lecturas()).hasSize(10);
            assertThat(columnas.lecturas()).extracting(Columnas.FilaDeLectura::numero)
                    .containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
            assertThat(columnas.lecturas()).allSatisfy(
                    l -> assertThat(l.valores()).containsExactly("40,0", "80,0", "120,0"));
            assertThat(repetibilidad.grafica().ancho()).isEqualTo(200);
            assertThat(repetibilidad.grafica().leyenda()).isEqualTo("E ± U de cada punto · banda gris: ±EMP");
            // Se sigue diciendo «puntos» (D6), y las filas se siguen llenando: las usan el resumen y las pruebas.
            assertThat(repetibilidad.descripcion()).isEqualTo("3 puntos · 10 lecturas por punto");
            assertThat(repetibilidad.nota().texto()).isEqualTo("3 de 3 conformes, ninguno con *.");
            assertThat(repetibilidad.nota().remate()).isNull();
            assertThat(repetibilidad.filas()).hasSize(3);
            comoSusFilas(repetibilidad);
        }

        @Test
        @DisplayName("una sola carga también va en columna")
        void unaCarga() {
            Prueba repetibilidad = prueba(hoja(repetibilidadDeBalanza(1)), CalibrationSnapshot.Test.REPETIBILIDAD);

            assertThat(repetibilidad.columnas().cargas()).hasSize(1);
            assertThat(repetibilidad.columnas().lecturas()).hasSize(10);
            assertThat(repetibilidad.grafica().ancho()).isEqualTo(200);
            comoSusFilas(repetibilidad);
        }

        @Test
        @DisplayName("tres cargas en columnas, y con cuatro en renglones como en cualquier equipo, con la gráfica de 300")
        void tresYCuatro() {
            Prueba tres = prueba(hoja(repetibilidadDeBalanza(3)), CalibrationSnapshot.Test.REPETIBILIDAD);
            Prueba cuatro = prueba(hoja(repetibilidadDeBalanza(4)), CalibrationSnapshot.Test.REPETIBILIDAD);
            Prueba generica = prueba(hoja(UnaCalibracion.repetibilidad(4, 10)), CalibrationSnapshot.Test.REPETIBILIDAD);

            assertThat(tres.columnas().cargas()).hasSize(3);
            assertThat(cuatro.columnas()).isNull();
            assertThat(cuatro.grafica().ancho()).isEqualTo(300);
            assertThat(cuatro).isEqualTo(generica);
        }

        @Test
        @DisplayName("treinta lecturas por carga: treinta filas de lectura")
        void treintaLecturas() {
            Prueba repetibilidad = prueba(hoja(UnaCalibracion.bascula(30)), CalibrationSnapshot.Test.REPETIBILIDAD);

            assertThat(repetibilidad.columnas().lecturas()).hasSize(30);
            assertThat(repetibilidad.columnas().lecturas().get(29).valores()).containsExactly("40,0", "80,0", "120,0");
            assertThat(repetibilidad.descripcion()).isEqualTo("3 puntos · 30 lecturas por punto");
            comoSusFilas(repetibilidad);
        }

        @Test
        @DisplayName("en puntos libres la referencia es la lectura del patrón, una por punto, y las columnas la llevan en"
                + " su fila «Patrón»; mezclados, la fila dice «Referencia» y cada carga de qué es (2026-12-16)")
        void patronYMezcla() {
            UnaCalibracion libres = UnaCalibracion.termohigrometro()
                    .conPlantilla(p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.BALANZAS));
            Prueba temperatura = hoja(libres).parametros().get(0).pruebas().get(1);

            assertThat(temperatura.columnaReferencia()).isEqualTo("Patrón");
            assertThat(temperatura.columnas().cargas()).extracting(Columnas.Carga::referencia)
                    .containsExactly("19,4", "21,4", "19,8");
            assertThat(temperatura.columnas().cargas()).allSatisfy(c -> assertThat(c.tipoReferencia()).isNull());
            assertThat(temperatura.columnas().referencia()).isEqualTo("Patrón");
            assertThat(temperatura.largos()).isFalse();
            assertThat(temperatura.grafica().ancho()).isEqualTo(CalibrationSheet.Grafica.ANCHO_GRANDE);
            assertThat(temperatura.grafica().trazado()).isEqualTo(CalibrationSheet.Grafica.Trazado.GRANDE);
            comoSusFilas(temperatura);

            CalibrationSnapshot.Point primero = libres.plantilla().parametros().get(0).pruebas().get(1).puntos().get(0);
            UnaCalibracion mezcla = libres.conPlantilla(p -> UnaCalibracion.cambiarPruebas(p,
                    CalibrationSnapshot.Test.REPETIBILIDAD, t -> new CalibrationSnapshot.Test(t.id(), t.forma(),
                            t.repeticiones(), t.carga(), t.puntos().stream()
                                    .map(punto -> punto.id().equals(primero.id())
                                            ? new CalibrationSnapshot.Point(punto.id(), punto.orden(),
                                                    new BigDecimal("20.5"), null, punto.emp(), false)
                                            : punto)
                                    .toList())));
            Prueba mezclada = hoja(mezcla).parametros().get(0).pruebas().get(1);

            assertThat(mezclada.columnaReferencia()).isEqualTo("Referencia");
            assertThat(mezclada.columnas().cargas()).extracting(Columnas.Carga::tipoReferencia)
                    .containsExactly("nominal", "patrón", "patrón");
            assertThat(mezclada.columnas().referencia()).isEqualTo("Referencia");
            assertThat(mezclada.descripcion()).isEqualTo("3 puntos · 10 lecturas por punto");
            comoSusFilas(mezclada);
        }

        @Test
        @DisplayName("un borrador sin lecturas: las diez filas de lectura con rayas, y sin gráfica")
        void borradorSinLecturas() {
            UnaCalibracion base = UnaCalibracion.bascula().borrador();
            for (int i = 0; i < 3; i++) {
                base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, i));
            }

            Prueba repetibilidad = prueba(hoja(base), CalibrationSnapshot.Test.REPETIBILIDAD);

            assertThat(repetibilidad.columnas().lecturas()).hasSize(10);
            assertThat(repetibilidad.columnas().lecturas()).allSatisfy(
                    l -> assertThat(l.valores()).containsExactly("—", "—", "—"));
            assertThat(repetibilidad.columnas().cargas()).allSatisfy(c -> {
                assertThat(c.media()).isEqualTo("—");
                assertThat(c.conforme()).isEqualTo("—");
            });
            assertThat(repetibilidad.grafica()).isNull();
            assertThat(repetibilidad.nota().texto()).isEqualTo("Sin resultados.");
        }

        @Test
        @DisplayName("un hueco en medio de las lecturas: cada una en la fila de su número de toma, y la raya en la que"
                + " falta, en las columnas con nominal, con la fila del patrón y apiladas")
        void huecoEnMedio() {
            UnaCalibracion nominal = UnaCalibracion.bascula().borrador();
            UnaCalibracion conPatron = UnaCalibracion.bascula().conRepetibilidadLibre("39.9", "79.9", "119.9")
                    .borrador();
            UnaCalibracion apilada = UnaCalibracion.repetibilidadEnGramos("0.000001", "0.000003", "0.00001",
                    List.of("500", "800", "1000")).borrador();
            UnaCalibracion apiladaConPatron = UnaCalibracion.repetibilidadEnGramos("0.000001", "0.000003", "0.00001",
                    List.of("500", "800", "1000")).conRepetibilidadLibre("499.999999", "799.999999", "999.999999")
                    .borrador();

            for (UnaCalibracion caso : List.of(nominal, conPatron, apilada, apiladaConPatron)) {
                UUID primera = caso.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 0);
                boolean largos = caso != nominal && caso != conPatron;
                String[] valores = largos ? new String[] {"500.000001", "500.000002", "500.000004"}
                        : new String[] {"40.1", "40.2", "40.4"};
                UnaCalibracion conHueco = caso.conLecturasNumeradas(primera, "1=" + valores[0], "2=" + valores[1],
                        "4=" + valores[2]);

                Prueba repetibilidad = prueba(hoja(conHueco), CalibrationSnapshot.Test.REPETIBILIDAD);

                assertThat(repetibilidad.largos()).isEqualTo(largos);
                List<String> primeraColumna = repetibilidad.columnas().lecturas().stream()
                        .map(l -> l.valores().get(0)).toList();
                assertThat(primeraColumna.subList(0, 5)).as("la primera carga, de la toma 1 a la 5").containsExactly(
                        valores[0].replace('.', ','), valores[1].replace('.', ','), "—", valores[2].replace('.', ','),
                        "—");
            }
        }

        @Test
        @DisplayName("un borrador a medias: las lecturas que hay, rayas en las que faltan, y siempre diez filas")
        void borradorAMedias() {
            UnaCalibracion base = UnaCalibracion.bascula().borrador();
            base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 1), "80.0", "80.1", "80.0");
            base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 2));

            Prueba repetibilidad = prueba(hoja(base), CalibrationSnapshot.Test.REPETIBILIDAD);

            assertThat(repetibilidad.columnas().lecturas()).hasSize(10);
            assertThat(repetibilidad.columnas().lecturas().get(1).valores()).containsExactly("40,0", "80,1", "—");
            assertThat(repetibilidad.columnas().lecturas().get(3).valores()).containsExactly("40,0", "—", "—");
            assertThat(repetibilidad.columnas().cargas().get(0).conforme()).isEqualTo("Sí");
            comoSusFilas(repetibilidad);
        }

        @Test
        @DisplayName("con asterisco y con daga: «Sí» marcado y el EMP con †, como en la fila")
        void asteriscoYDaga() {
            UnaCalibracion base = UnaCalibracion.termohigrometro()
                    .conPlantilla(p -> UnaCalibracion.enFamilia(UnaCalibracion.cambiarPruebas(p,
                            CalibrationSnapshot.Test.REPETIBILIDAD, t -> new CalibrationSnapshot.Test(t.id(), t.forma(),
                                    t.repeticiones(), t.carga(), t.puntos().stream()
                                            .map(punto -> new CalibrationSnapshot.Point(punto.id(), punto.orden(),
                                                    punto.valor(), punto.posicion(), punto.emp(), true))
                                            .toList())), CalibrationSnapshot.BALANZAS));

            Prueba humedad = hoja(base).parametros().get(1).pruebas().get(1);

            assertThat(humedad.columnas().cargas()).extracting(CalibrationSheetComposerScaleTest::carga).containsExactly(
                    "X1 | 53 | 54,1 | +1,1 | 0,32 | ±2,1 | ±3 † | Sí *",
                    "X2 | 50 | 50,2 | +0,2 | 0,42 | ±2,1 | ±3 † | Sí",
                    "X3 | 48 | 49,0 | +1,0 | 0,0 | ±2,1 | ±3 † | Sí *");
            assertThat(humedad.nota().asterisco()).isTrue();
            assertThat(humedad.nota().daga()).isTrue();
            comoSusFilas(humedad);
        }

        @Test
        @DisplayName("una carga no conforme: «No» y fuera, como en la fila")
        void noConforme() {
            UnaCalibracion bascula = UnaCalibracion.bascula();
            String[] lejos = new String[10];
            java.util.Arrays.fill(lejos, "81.5");
            UnaCalibracion base = bascula.conLecturas(bascula.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 1), lejos);

            Prueba repetibilidad = prueba(hoja(base), CalibrationSnapshot.Test.REPETIBILIDAD);

            assertThat(repetibilidad.columnas().cargas().get(1)).extracting(Columnas.Carga::conforme,
                    Columnas.Carga::fuera).containsExactly("No", true);
            assertThat(repetibilidad.grafica().puntos().get(1).fuera()).isTrue();
            comoSusFilas(repetibilidad);
        }

        @Test
        @DisplayName("0,0001 g cerca de 200 g y 0,01 g hasta 5000 g caben en columnas a lo ancho de la hoja")
        void muchosDecimalesYCargasGrandes() {
            Prueba analitica = prueba(hoja(UnaCalibracion.repetibilidadEnGramos("0.0001", "0.0003", "0.001",
                    List.of("100", "199.9", "200"))), CalibrationSnapshot.Test.REPETIBILIDAD);
            Prueba grande = prueba(hoja(UnaCalibracion.repetibilidadEnGramos("0.01", "0.05", "0.5",
                    List.of("1000", "2500", "5000"))), CalibrationSnapshot.Test.REPETIBILIDAD);

            assertThat(analitica.columnas()).isNotNull();
            assertThat(analitica.columnas().lecturas().get(2).valores()).containsExactly("100,0002", "199,9002", "200,0002");
            assertThat(grande.columnas()).isNotNull();
            assertThat(grande.columnas().lecturas().get(2).valores()).containsExactly("1000,02", "2500,02", "5000,02");
        }

        @Test
        @DisplayName("lo que no cabría a lo ancho ni cediendo la gráfica ya no sale en renglones sino apilado, con la"
                + " gráfica de 300 (2026-12-16)")
        void noCabeEnColumnas() {
            Prueba micro = prueba(hoja(UnaCalibracion.repetibilidadEnGramos("0.000001", "0.000003", "0.00001",
                    List.of("500", "800", "1000"))), CalibrationSnapshot.Test.REPETIBILIDAD);

            assertThat(micro.columnas()).isNotNull();
            assertThat(micro.largos()).isTrue();
            assertThat(micro.grafica().ancho()).isEqualTo(300);
            assertThat(micro.filas()).hasSize(3);
            comoSusFilas(micro);
        }

        @Test
        @DisplayName("sin familia, la báscula de la maqueta sale en renglones con la gráfica de 300")
        void sinFamilia() {
            Prueba repetibilidad = prueba(hoja(UnaCalibracion.bascula().conPlantilla(
                    p -> UnaCalibracion.enFamilia(p, null))), CalibrationSnapshot.Test.REPETIBILIDAD);

            assertThat(repetibilidad.columnas()).isNull();
            assertThat(repetibilidad.grafica().ancho()).isEqualTo(300);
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
        @DisplayName("termometría sale igual que sin familia salvo la repetibilidad, que va en columnas con la fila del"
                + " patrón (2026-12-16)")
        void termometria() {
            CalibrationSheet conFamilia = hoja(UnaCalibracion.termohigrometro().conPlantilla(
                    p -> UnaCalibracion.enFamilia(p, "TERMOMETRIA")));
            CalibrationSheet sinFamilia = hoja(UnaCalibracion.termohigrometro());

            for (int i = 0; i < 2; i++) {
                Prueba exactitudCon = conFamilia.parametros().get(i).pruebas().get(0);
                assertThat(exactitudCon).isEqualTo(sinFamilia.parametros().get(i).pruebas().get(0));
                Prueba repetibilidadCon = conFamilia.parametros().get(i).pruebas().get(1);
                Prueba repetibilidadSin = sinFamilia.parametros().get(i).pruebas().get(1);
                assertThat(repetibilidadCon.columnas().referencia()).isEqualTo("Patrón");
                assertThat(repetibilidadSin.columnas()).isNull();
                assertThat(repetibilidadCon.filas()).isEqualTo(repetibilidadSin.filas());
                assertThat(repetibilidadCon.descripcion()).isEqualTo(repetibilidadSin.descripcion())
                        .isEqualTo("3 puntos · el patrón una vez y 10 lecturas del equipo por punto");
            }
            assertThat(conFamilia.trazabilidad()).isEqualTo(sinFamilia.trazabilidad());
            assertThat(conFamilia.resumen()).isEqualTo(sinFamilia.resumen());
            assertThat(conFamilia.incertidumbre()).isEqualTo(sinFamilia.incertidumbre());
        }

        @Test
        @DisplayName("un borrador toma la familia de la calibración de hoy")
        void borrador() {
            CalibrationSheet hoja = hoja(UnaCalibracion.bascula().borrador());

            assertThat(prueba(hoja, CalibrationSnapshot.Test.POSICIONES).plato()).isNotNull();
        }
    }
}

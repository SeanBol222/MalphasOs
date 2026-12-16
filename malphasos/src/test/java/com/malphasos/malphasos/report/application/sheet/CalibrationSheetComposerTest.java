package com.malphasos.malphasos.report.application.sheet;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Fila;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * El informe de calibración tal como se imprime (2026-12-11), con los dos ejemplos de la maqueta que el usuario
 * aprobó: el termohigrómetro y la balanza. Lo esperado son las tablas de la maqueta, celda a celda.
 */
class CalibrationSheetComposerTest {

    private static CalibrationSheet hoja(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());
    }

    /** Una fila como la dice la maqueta: punto, referencia, lectura, E, U, EMP y conforme. */
    private static String exactitud(Fila fila) {
        return String.join(" | ", fila.punto(), fila.referencia(), fila.lectura(), fila.error(), fila.incertidumbre(),
                fila.emp(), fila.conforme() + (fila.marcado() ? " *" : ""));
    }

    /** Una fila de repetibilidad: punto, referencia, lecturas, media, E, s, U, EMP y conforme. */
    private static String repetibilidad(Fila fila) {
        return String.join(" | ", fila.punto(), fila.referencia(),
                String.join(" ", fila.lecturas().stream().flatMap(List::stream).toList()), fila.media(), fila.error(),
                fila.desviacion(), fila.incertidumbre(), fila.emp(), fila.conforme() + (fila.marcado() ? " *" : ""));
    }

    private static Prueba prueba(CalibrationSheet hoja, int parametro, int prueba) {
        return hoja.parametros().get(parametro).pruebas().get(prueba);
    }

    @Nested
    @DisplayName("El termohigrómetro de la maqueta")
    class Termohigrometro {

        private final CalibrationSheet hoja = hoja(UnaCalibracion.termohigrometro());

        @Test
        @DisplayName("la portada: estado, equipo con su rango, condiciones y el patrón una vez con la U de cada parámetro")
        void portada() {
            assertThat(hoja.numero()).isEqualTo("8C42F1");
            assertThat(hoja.numeroOrden()).isEqualTo("51F0B8");
            assertThat(hoja.borrador()).isFalse();
            assertThat(hoja.estado()).isEqualTo(new CalibrationSheet.Estado("Apto para el servicio", "25 ago 2026",
                    "25 ago 2027", "16 de 16", "7 con *"));
            assertThat(hoja.equipo().rango()).isEqualTo("−20 °C a 50 °C · 10 a 100 %HR");
            assertThat(hoja.equipo().serie()).isEqualTo("ETHMX1162");
            assertThat(hoja.equipo().uuid()).isEqualTo("A3F9C2");
            assertThat(hoja.metodo()).startsWith("Método comparativo");
            assertThat(hoja.condiciones()).isEqualTo(
                    new CalibrationSheet.Condiciones("19,7 °C → 19,9 °C", "55 %HR → 52 %HR", "No registrada"));

            assertThat(hoja.trazabilidad()).singleElement().satisfies(patron -> {
                assertThat(patron.nombre()).isEqualTo("Termohigrómetro digital");
                // Un solo patrón por parámetro: ninguno lleva ‡.
                assertThat(patron.decide()).isFalse();
                assertThat(patron.detalle()).isEqualTo("KTJ TA218B · Serie 4812 · Código 3181");
                assertThat(patron.certificado()).isEqualTo("CC 485407");
                assertThat(patron.calibrado()).isEqualTo("10 nov 2025");
                assertThat(patron.vence()).isEqualTo("vence 10 nov 2026");
                assertThat(patron.parametros()).containsExactly("Temperatura", "Humedad relativa");
                assertThat(patron.incertidumbres()).containsExactly("±0,3 °C · k = 2", "±2 %HR · k = 2");
            });
            assertThat(hoja.notasTrazabilidad()).isEmpty();
        }

        @Test
        @DisplayName("temperatura: puntos libres con «Patrón», el signo puesto y «0,00» en la s sin dispersión")
        void temperatura() {
            CalibrationSheet.Parametro temperatura = hoja.parametros().get(0);
            assertThat(temperatura.numero()).isEqualTo(1);
            assertThat(temperatura.meta())
                    .isEqualTo("Unidad °C · Resolución d = 0,1 °C · Patrón: termohigrómetro digital KTJ TA218B");

            Prueba exactitud = temperatura.pruebas().get(0);
            assertThat(exactitud.nombre()).isEqualTo("Exactitud");
            assertThat(exactitud.descripcion()).isEqualTo("5 puntos · una lectura por punto");
            assertThat(exactitud.columnaReferencia()).isEqualTo("Patrón");
            assertThat(exactitud.filas()).extracting(CalibrationSheetComposerTest::exactitud).containsExactly(
                    "X1 | 19,4 | 20,4 | +1,00 | ±0,31 | ±3 | Sí",
                    "X2 | 19,3 | 20,4 | +1,10 | ±0,31 | ±3 | Sí",
                    "X3 | 21,4 | 22,4 | +1,00 | ±0,31 | ±3 | Sí",
                    "X4 | 24,1 | 25,5 | +1,40 | ±0,31 | ±3 | Sí",
                    "X5 | 19,8 | 20,8 | +1,00 | ±0,31 | ±3 | Sí");
            assertThat(exactitud.nota()).isEqualTo(
                    new CalibrationSheet.Nota("5 de 5 conformes, ninguno con *.", false, false));

            Prueba repetibilidad = temperatura.pruebas().get(1);
            assertThat(repetibilidad.repetibilidad()).isTrue();
            // Con el patrón en cada toma (2026-12-15): sus tomas junto a las del equipo, y su media de referencia.
            assertThat(repetibilidad.columnaLecturas()).isEqualTo("Lecturas del patrón y del equipo, de la 1 a la 10");
            assertThat(repetibilidad.columnaReferencia()).isEqualTo("Media del patrón");
            assertThat(repetibilidad.filas()).allSatisfy(f -> assertThat(f.conPatronPorToma()).isTrue());
            assertThat(repetibilidad.filas()).extracting(CalibrationSheetComposerTest::repetibilidad).containsExactly(
                    "X1 | 19,40 | 20,5 20,5 20,5 20,4 20,5 20,4 20,5 20,5 20,5 20,5 | 20,48 | +1,08 | 0,042 | ±0,31 | ±3 | Sí",
                    "X2 | 21,40 | 22,5 22,5 22,5 22,5 22,5 22,5 22,5 22,5 22,5 22,5 | 22,50 | +1,10 | 0,00 | ±0,31 | ±3 | Sí",
                    "X3 | 19,80 | 20,9 20,9 20,9 20,5 20,9 20,9 20,9 20,8 20,9 20,9 | 20,85 | +1,05 | 0,13 | ±0,32 | ±3 | Sí");
        }

        @Test
        @DisplayName("humedad: errores negativos con «−» y los puntos con * solo donde |E| + U supera el EMP")
        void humedad() {
            Prueba exactitud = prueba(hoja, 1, 0);
            assertThat(exactitud.filas()).extracting(CalibrationSheetComposerTest::exactitud).containsExactly(
                    "X1 | 55 | 54 | −1,0 | ±2,1 | ±3 | Sí *",
                    "X2 | 50 | 48 | −2,0 | ±2,1 | ±3 | Sí *",
                    "X3 | 52 | 50 | −2,0 | ±2,1 | ±3 | Sí *",
                    "X4 | 56 | 55 | −1,0 | ±2,1 | ±3 | Sí *",
                    "X5 | 50 | 49 | −1,0 | ±2,1 | ±3 | Sí *");
            assertThat(exactitud.nota()).isEqualTo(new CalibrationSheet.Nota("5 de 5 conformes, 5 con *.", true, false));

            Prueba repetibilidad = prueba(hoja, 1, 1);
            assertThat(repetibilidad.filas()).extracting(CalibrationSheetComposerTest::repetibilidad).containsExactly(
                    "X1 | 53,0 | 54 54 54 54 54 54 54 54 55 54 | 54,1 | +1,1 | 0,32 | ±2,1 | ±3 | Sí *",
                    "X2 | 50,0 | 51 50 50 50 50 50 50 50 51 50 | 50,2 | +0,2 | 0,42 | ±2,1 | ±3 | Sí",
                    "X3 | 48,0 | 49 49 49 49 49 49 49 49 49 49 | 49,0 | +1,0 | 0,0 | ±2,1 | ±3 | Sí *");
            assertThat(repetibilidad.nota().texto()).isEqualTo("3 de 3 conformes, 2 con *.");
        }

        @Test
        @DisplayName("el cierre: resumen con total, la incertidumbre del patrón y la leyenda del * por parámetro")
        void cierre() {
            assertThat(hoja.resumen().filas()).containsExactly(
                    new CalibrationSheet.FilaResumen("Temperatura", "8 de 8", "0", "+1,40 °C",
                            "Exactitud · X4, patrón 24,1 °C", "±0,32 °C"),
                    new CalibrationSheet.FilaResumen("Humedad relativa", "8 de 8", "7", "−2,0 %HR",
                            "Exactitud · X2 y X3, patrón 50 y 52 %HR", "±2,1 %HR"));
            assertThat(hoja.resumen().total()).isEqualTo(new CalibrationSheet.FilaResumen("Total", "16 de 16", "7", "",
                    "", ""));

            assertThat(hoja.incertidumbre().texto()).startsWith("La incertidumbre expandida U de cada resultado se"
                    + " evaluó según la Guía para la expresión de la incertidumbre de medida (GUM, JCGM 100:2008).");
            assertThat(hoja.incertidumbre().filas()).containsExactly(
                    new CalibrationSheet.FilaIncertidumbre("Temperatura",
                            "Termohigrómetro digital KTJ TA218B · CC 485407", "0,3 °C", "2", "0,1 °C"),
                    new CalibrationSheet.FilaIncertidumbre("Humedad relativa",
                            "Termohigrómetro digital KTJ TA218B · CC 485407", "2 %HR", "2", "1 %HR"));
            assertThat(hoja.incertidumbre().nota()).isNull();

            assertThat(hoja.conformidad().texto()).endsWith("Con esta regla, los 16 puntos calibrados son conformes.");
            assertThat(hoja.conformidad().leyenda()).endsWith("Le pasa a 7 puntos, todos de humedad relativa.");
        }

        @Test
        @DisplayName("sin garantía, sin código de formato en el pie, sin la aclaración del informe técnico")
        void sinGarantia() {
            assertThat(hoja.pie()).isEqualTo("Carrera 1 N.º 2-3, Ciudad de Ejemplo · 300 000 0000")
                    .doesNotContain("FT-002");
            // La empresa del ejemplo no tiene aclaración de calibración (V73): no sale, y nunca la del mantenimiento.
            assertThat(hoja.aclaracion()).isNull();
            assertThat(hoja.toString()).doesNotContain(UnInforme.GARANTIA)
                    .doesNotContain("Mantenimiento realizado bajo el protocolo de la empresa.");
            assertThat(hoja.reproduccion()).isEqualTo("Este informe solo puede reproducirse completo; su reproducción"
                    + " parcial requiere la autorización escrita de Servicios de Ejemplo S.A.S.");
        }

        @Test
        @DisplayName("como mucho dos correos del cliente, también en un informe cerrado con más")
        void dosCorreos() {
            UnaCalibracion conTres = UnaCalibracion.termohigrometro();
            conTres.correos = List.of("uno@ejemplo.co", "dos@ejemplo.co", "tres@ejemplo.co");

            assertThat(hoja(conTres).cliente().correo()).isEqualTo("uno@ejemplo.co · dos@ejemplo.co");
        }
    }

    @Nested
    @DisplayName("La balanza de la maqueta")
    class Balanza {

        private final CalibrationSheet hoja = hoja(UnaCalibracion.balanza());

        @Test
        @DisplayName("con nominal: «Nominal», las lecturas con los decimales de la resolución y «0,000» sin signo")
        void exactitud() {
            Prueba exactitud = prueba(hoja, 0, 0);
            assertThat(exactitud.columnaReferencia()).isEqualTo("Nominal");
            assertThat(exactitud.filas()).extracting(CalibrationSheetComposerTest::exactitud).containsExactly(
                    "X1 | 40,0 | 40,0 | 0,000 | ±0,083 | ±1 | Sí",
                    "X2 | 60,0 | 60,0 | 0,000 | ±0,083 | ±1 | Sí",
                    "X3 | 80,0 | 80,0 | 0,000 | ±0,083 | ±1 | Sí",
                    "X4 | 100,0 | 100,0 | 0,000 | ±0,083 | ±1 | Sí",
                    "X5 | 120,0 | 120,0 | 0,000 | ±0,083 | ±1 | Sí");
        }

        @Test
        @DisplayName("las posiciones: «Posición» y «Carga», una carga de 60,0 kg en cinco posiciones del plato")
        void posiciones() {
            Prueba posiciones = prueba(hoja, 0, 1);
            assertThat(posiciones.descripcion()).isEqualTo("una carga de 60,0 kg en 5 posiciones");
            assertThat(posiciones.columnaPunto()).isEqualTo("Posición");
            assertThat(posiciones.columnaReferencia()).isEqualTo("Carga");
            assertThat(posiciones.filas()).extracting(CalibrationSheetComposerTest::exactitud).containsExactly(
                    "1 · Centro | 60,0 | 60,0 | 0,000 | ±0,083 | ±1 | Sí",
                    "2 · Adelante izq. | 60,0 | 60,0 | 0,000 | ±0,083 | ±1 | Sí",
                    "3 · Atrás izq. | 60,0 | 60,0 | 0,000 | ±0,083 | ±1 | Sí",
                    "4 · Atrás der. | 60,0 | 60,0 | 0,000 | ±0,083 | ±1 | Sí",
                    "5 · Adelante der. | 60,0 | 59,9 | −0,100 | ±0,083 | ±1 | Sí");
            // En la gráfica, solo el número de la posición.
            assertThat(posiciones.grafica().puntos()).extracting(CalibrationSheet.Punto::etiqueta)
                    .containsExactly("1", "2", "3", "4", "5");
        }

        @Test
        @DisplayName("la repetibilidad con nominal, y su media y su s con las cifras de la U")
        void repetibilidad() {
            assertThat(prueba(hoja, 0, 2).filas()).extracting(CalibrationSheetComposerTest::repetibilidad)
                    .containsExactly(
                            "X1 | 40,0 | 40,0 40,0 40,0 40,0 40,0 40,0 40,0 40,0 40,0 40,0 | 40,000 | 0,000 | 0,000 | ±0,083 | ±1 | Sí",
                            "X2 | 80,0 | 80,0 80,0 80,0 80,0 80,0 80,0 80,0 80,0 80,0 80,0 | 80,000 | 0,000 | 0,000 | ±0,083 | ±1 | Sí",
                            "X3 | 120,0 | 120,0 120,0 120,0 120,0 120,0 120,0 120,0 120,0 120,0 120,0 | 120,000 | 0,000 | 0,000 | ±0,083 | ±1 | Sí");
        }

        @Test
        @DisplayName("tres patrones: ‡ en el que decide la U, con su nota, y la resolución que cuenta en cero")
        void tresPatrones() {
            assertThat(hoja.trazabilidad()).extracting(CalibrationSheet.Patron::nombre, CalibrationSheet.Patron::decide)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("Pesa 5 kg", true),
                            org.assertj.core.groups.Tuple.tuple("Pesa 10 kg", false),
                            org.assertj.core.groups.Tuple.tuple("Pesa 20 kg", false));
            assertThat(hoja.notasTrazabilidad()).containsExactly(
                    "‡ El patrón que decide la incertidumbre de masa: el de mayor U / k de los tres.");
            assertThat(hoja.parametros().get(0).meta()).isEqualTo("Unidad kg · Resolución d = 0,1 kg, también en cero"
                    + " · Patrones: pesa 5 kg, pesa 10 kg y pesa 20 kg");

            assertThat(hoja.incertidumbre().filas()).containsExactly(new CalibrationSheet.FilaIncertidumbre("Masa",
                    "Pesa 5 kg ‡ SIGMA Clase M1 · CAP-1642-26", "0,012 kg", "2", "0,1 kg, dos veces"));
            assertThat(hoja.incertidumbre().nota())
                    .isEqualTo("La resolución cuenta dos veces: al poner el equipo en cero y al leer la carga.");
        }

        @Test
        @DisplayName("el cierre: sin total con un parámetro, el mayor error en su posición, y sin leyenda del *")
        void cierre() {
            assertThat(hoja.estado().conformes()).isEqualTo("13 de 13");
            assertThat(hoja.estado().marcados()).isNull();
            assertThat(hoja.resumen().filas()).containsExactly(new CalibrationSheet.FilaResumen("Masa", "13 de 13", "0",
                    "−0,100 kg", "Posiciones · Adelante der.", "±0,083 kg"));
            assertThat(hoja.resumen().total()).isNull();
            assertThat(hoja.conformidad().texto()).endsWith("los 13 puntos calibrados son conformes.");
            assertThat(hoja.conformidad().leyenda()).isNull();
            assertThat(prueba(hoja, 0, 0).nota().asterisco()).isFalse();
        }
    }

    @Nested
    @DisplayName("Lo que la maqueta no dibuja")
    class Casos {

        /** El primer punto de la exactitud de temperatura con nominal, y su lectura del patrón quitada. */
        private UnaCalibracion mezclada() {
            UnaCalibracion base = UnaCalibracion.termohigrometro();
            CalibrationSnapshot.Point primero = base.plantilla().parametros().get(0).pruebas().get(0).puntos().get(0);

            return base.conPlantilla(plantilla -> conPunto(plantilla, new CalibrationSnapshot.Point(primero.id(),
                            primero.orden(), new BigDecimal("19.4"), null, primero.emp(), false)))
                    .conRegistro(registro -> sinLecturaPatron(registro, primero.id()));
        }

        @Test
        @DisplayName("una prueba que mezcla nominal y patrón dice «Referencia», y bajo cada valor de cuál es")
        void mezcla() {
            Prueba exactitud = prueba(hoja(mezclada()), 0, 0);

            assertThat(exactitud.columnaReferencia()).isEqualTo("Referencia");
            assertThat(exactitud.filas()).extracting(Fila::tipoReferencia)
                    .containsExactly("nominal", "patrón", "patrón", "patrón", "patrón");
            assertThat(exactitud.filas().get(0).referencia()).isEqualTo("19,4");
            // La que no mezcla no dice nada bajo el valor.
            assertThat(prueba(hoja(UnaCalibracion.termohigrometro()), 0, 0).filas()).extracting(Fila::tipoReferencia)
                    .containsOnlyNulls();
        }

        @Test
        @DisplayName("un EMP interpolado lleva † en su celda y su leyenda en la nota de la prueba")
        void interpolado() {
            UnaCalibracion base = UnaCalibracion.termohigrometro();
            CalibrationSnapshot.Point segundo = base.plantilla().parametros().get(0).pruebas().get(0).puntos().get(1);
            CalibrationSheet hoja = hoja(base.conPlantilla(plantilla -> conPunto(plantilla, new CalibrationSnapshot.Point(
                    segundo.id(), segundo.orden(), null, null, segundo.emp(), true))));

            assertThat(prueba(hoja, 0, 0).filas()).extracting(Fila::emp)
                    .containsExactly("±3", "±3 †", "±3", "±3", "±3");
            assertThat(prueba(hoja, 0, 0).nota().daga()).isTrue();
            assertThat(prueba(hoja, 0, 1).nota().daga()).isFalse();
        }

        @Test
        @DisplayName("una lectura fuera del EMP sale «No», no conforme, y la declaración cuenta los que no lo son")
        void noConforme() {
            UnaCalibracion base = UnaCalibracion.termohigrometro();
            UUID cuarto = base.plantilla().parametros().get(0).pruebas().get(0).puntos().get(3).id();
            CalibrationSheet hoja = hoja(base.conRegistro(registro -> conLectura(registro, cuarto, "28.5")));

            Fila fila = prueba(hoja, 0, 0).filas().get(3);
            assertThat(fila.conforme()).isEqualTo("No");
            assertThat(fila.fuera()).isTrue();
            assertThat(fila.error()).isEqualTo("+4,40");
            assertThat(hoja.estado().conformes()).isEqualTo("15 de 16");
            assertThat(hoja.conformidad().texto())
                    .endsWith("Con esta regla, 15 de los 16 puntos calibrados son conformes y 1 no lo es.");
            assertThat(prueba(hoja, 0, 0).grafica().puntos().get(3).fuera()).isTrue();
        }

        @Test
        @DisplayName("un borrador a medias: «—» en lo que falta, lo que falta en la nota y en la portada")
        void borradorAMedias() {
            UnaCalibracion base = UnaCalibracion.termohigrometro().borrador();
            UUID tercero = base.plantilla().parametros().get(0).pruebas().get(0).puntos().get(2).id();
            CalibrationSheet hoja = hoja(base.conRegistro(registro -> sinPunto(registro, tercero)));

            assertThat(hoja.borrador()).isTrue();
            Fila fila = prueba(hoja, 0, 0).filas().get(2);
            assertThat(List.of(fila.lectura(), fila.error(), fila.incertidumbre(), fila.conforme()))
                    .containsOnly("—");
            assertThat(fila.referencia()).isEqualTo("—");
            assertThat(prueba(hoja, 0, 0).nota().texto()).isEqualTo("4 de 4 conformes, ninguno con *. 1 sin resultado.");
            assertThat(hoja.estado().conformes()).isEqualTo("15 de 15 · 1 sin resultado");
            assertThat(hoja.estado().resultado()).isEqualTo("Sin registrar");
            // El punto sin resultado guarda su sitio en la gráfica.
            assertThat(prueba(hoja, 0, 0).grafica().puntos().get(2).y()).isNull();
        }

        @Test
        @DisplayName("fuera de servicio y sin lecturas: rayas, ninguna gráfica, sin próxima calibración")
        void fueraDeServicio() {
            UnaCalibracion base = UnaCalibracion.balanza().conRegistro(registro -> new CalibrationRecord(
                    registro.condiciones(), registro.parametros().stream()
                            .map(p -> new ParameterRecord(p.idParametro(), p.idUnidad(), null, p.patrones(), List.of()))
                            .toList()));
            base.resultado = ServiceResult.FUERA_DE_SERVICIO;
            CalibrationSheet hoja = hoja(base);

            assertThat(hoja.estado()).isEqualTo(new CalibrationSheet.Estado("No apto para el servicio", "25 ago 2026",
                    "—", "Sin lecturas", null));
            assertThat(hoja.parametros().get(0).pruebas()).allSatisfy(prueba -> {
                assertThat(prueba.grafica()).isNull();
                assertThat(prueba.nota().texto()).isEqualTo("Sin resultados.");
                assertThat(prueba.filas()).allSatisfy(fila -> {
                    assertThat(fila.lectura()).isEqualTo("—");
                    assertThat(fila.error()).isEqualTo("—");
                    assertThat(fila.conforme()).isEqualTo("—");
                });
            });
            assertThat(hoja.parametros().get(0).meta()).contains("Resolución sin registrar");
            assertThat(hoja.resumen().filas()).containsExactly(
                    new CalibrationSheet.FilaResumen("Masa", "—", "—", "—", "—", "—"));
            assertThat(hoja.conformidad().texto()).endsWith("Con esta regla, no se calculó ningún punto.");
        }

        @Test
        @DisplayName("un borrador con lecturas de una plantilla que ya no existe lo avisa en su parámetro, y no calcula")
        void obsoleto() {
            UnaCalibracion base = UnaCalibracion.termohigrometro().borrador();
            UUID temperatura = base.plantilla().parametros().get(0).id();
            CalibrationSheet hoja = hoja(base.conRegistro(registro -> new CalibrationRecord(registro.condiciones(),
                    registro.parametros().stream()
                            .map(p -> p.idParametro().equals(temperatura)
                                    ? new ParameterRecord(p.idParametro(), UUID.randomUUID(), p.resolucion(), List.of(),
                                            p.puntos())
                                    : p)
                            .toList())));

            assertThat(hoja.parametros().get(0).aviso()).startsWith("Las lecturas de este parámetro se registraron"
                    + " con una versión de la plantilla que ya no existe");
            assertThat(hoja.parametros().get(1).aviso()).isNull();
            assertThat(prueba(hoja, 0, 0).filas()).extracting(Fila::error).containsOnly("—");
        }

        @Test
        @DisplayName("treinta lecturas por punto van en líneas de diez")
        void lineasDeDiez() {
            Fila fila = prueba(hoja(UnaCalibracion.repetibilidad(2, 30)), 0, 0).filas().get(0);

            assertThat(fila.lecturas()).hasSize(3).allSatisfy(linea -> assertThat(linea).hasSize(10));
            assertThat(fila.lecturas().get(0)).startsWith("20,0", "20,1", "20,2");
            assertThat(prueba(hoja(UnaCalibracion.repetibilidad(2, 30)), 0, 0).columnasLectura()).isEqualTo(10);
            assertThat(prueba(hoja(UnaCalibracion.repetibilidad(2, 3)), 0, 0).columnasLectura()).isEqualTo(3);
        }
    }

    // ---------------------------------------------------------------------------------------------- piezas

    private static CalibrationSnapshot conPunto(CalibrationSnapshot plantilla, CalibrationSnapshot.Point nuevo) {
        return new CalibrationSnapshot(plantilla.metodo(), plantilla.parametros().stream()
                .map(p -> new CalibrationSnapshot.Parameter(p.id(), p.nombre(), p.idUnidad(), p.unidad(),
                        p.resolucionEnCero(), p.pruebas().stream()
                        .map(t -> new CalibrationSnapshot.Test(t.id(), t.forma(), t.repeticiones(), t.carga(),
                                t.puntos().stream().map(punto -> punto.id().equals(nuevo.id()) ? nuevo : punto).toList()))
                        .toList()))
                .toList(), plantilla.reglaDecision(), plantilla.calculo());
    }

    private static CalibrationRecord cambiarPuntos(CalibrationRecord registro,
            java.util.function.Function<List<PointRecord>, List<PointRecord>> cambio) {
        return new CalibrationRecord(registro.condiciones(), registro.parametros().stream()
                .map(p -> new ParameterRecord(p.idParametro(), p.idUnidad(), p.resolucion(), p.patrones(),
                        cambio.apply(p.puntos())))
                .toList());
    }

    private static CalibrationRecord sinLecturaPatron(CalibrationRecord registro, UUID punto) {
        return cambiarPuntos(registro, puntos -> puntos.stream()
                .map(p -> p.idPunto().equals(punto) ? new PointRecord(p.idPunto(), null, p.lecturas()) : p)
                .toList());
    }

    private static CalibrationRecord sinPunto(CalibrationRecord registro, UUID punto) {
        return cambiarPuntos(registro, puntos -> puntos.stream().filter(p -> !p.idPunto().equals(punto)).toList());
    }

    private static CalibrationRecord conLectura(CalibrationRecord registro, UUID punto, String valor) {
        return cambiarPuntos(registro, puntos -> puntos.stream()
                .map(p -> p.idPunto().equals(punto) ? new PointRecord(p.idPunto(), p.lecturaPatron(),
                        List.of(new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading(1,
                                new BigDecimal(valor))))
                        : p)
                .toList());
    }
}

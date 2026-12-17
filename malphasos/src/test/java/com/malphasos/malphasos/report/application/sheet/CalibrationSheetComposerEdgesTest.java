package com.malphasos.malphasos.report.application.sheet;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Fila;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.model.ReportDocumentView;
import com.malphasos.malphasos.report.application.services.serviceReport.calibration.CalibrationSource;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceReport;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationStandardCopy;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Lo que el informe de calibración imprime en los casos que la maqueta no dibujó (2026-12-11): cargas grandes sin
 * separador de miles, lecturas con los decimales de la resolución, un parámetro sin patrón, un segundo patrón copiado
 * en otra unidad, y sobre todo que un informe cerrado imprime lo que congeló su cierre —también cuando calcular hoy
 * daría otra cosa— y uno cerrado en la versión 3 se calcula contra el día de su cierre.
 */
class CalibrationSheetComposerEdgesTest {

    /**
     * Años después del servicio. Un certificado vencido no cambia ningún número —solo añade lo que falta para cerrar—,
     * así que lo que distingue lo congelado de lo calculado hoy es {@link UnaCalibracion#conPrimerPuntoAlterado}.
     */
    private static final LocalDate MUCHO_DESPUES = LocalDate.of(2030, 1, 1);

    private static CalibrationSheet hoja(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());
    }

    /** Una fila de exactitud o de posiciones: punto, referencia, lectura, E, U, EMP y conforme. */
    private static String fila(Fila fila) {
        return String.join(" | ", fila.punto(), fila.referencia(), fila.lectura(), fila.error(), fila.incertidumbre(),
                fila.emp(), fila.conforme() + (fila.marcado() ? " *" : ""));
    }

    private static Prueba prueba(CalibrationSheet hoja, int parametro, int prueba) {
        return hoja.parametros().get(parametro).pruebas().get(prueba);
    }

    /** Un plantilla de hoy que no se puede pedir: un cerrado no la necesita. */
    private static Supplier<CalibrationSnapshot> sinPlantillaDeHoy() {
        return () -> {
            throw new AssertionError("un reporte cerrado no pide la plantilla de hoy");
        };
    }

    /** El informe de un reporte cerrado con ese documento, leído un día en que los certificados ya vencieron. */
    private static CalibrationSheet cerrado(UnaCalibracion base, ReportDocument documento) {
        ServiceReport reporte = base.cerradoCon(documento);
        CalibrationSource.Outcome calibracion = CalibrationSource.of(reporte, sinPlantillaDeHoy(),
                plantilla -> Map.of(), MUCHO_DESPUES);
        assertThat(calibracion.congelado()).isTrue();

        return CalibrationSheetComposer.compose(
                new ReportDocumentView(reporte, documento, null, null, null, true, null, null), calibracion);
    }

    @Nested
    @DisplayName("Cargas grandes en gramos")
    class Gramos {

        @Test
        @DisplayName("sin separador de miles, también a la izquierda de la coma: «11234», «+1230», «±210»")
        void sinMiles() {
            CalibrationSheet hoja = hoja(UnaCalibracion.gramos("100", "200", "2000", "10000", List.of("10000"),
                    List.of("11234")));

            // u = √((200 / 2)² + (100 / 2√3)²) = 104,08 g y U = 208,2 g, a dos cifras hacia arriba: 210. El error,
            // 1234 g, a la decena de la U: 1230.
            assertThat(prueba(hoja, 0, 0).filas()).extracting(CalibrationSheetComposerEdgesTest::fila)
                    .containsExactly("X1 | 10000 | 11234 | +1230 | ±210 | ±2000 | Sí");
            assertThat(prueba(hoja, 0, 1).descripcion()).isEqualTo("una carga de 10000 g en 2 posiciones");
            // Un error que se redondea a cero, sin signo y sin coma cuando la U no tiene decimales.
            assertThat(prueba(hoja, 0, 1).filas()).extracting(CalibrationSheetComposerEdgesTest::fila)
                    .containsExactly("1 · Centro | 10000 | 10000 | 0 | ±210 | ±2000 | Sí",
                            "2 · Esquina | 10000 | 10000 | 0 | ±210 | ±2000 | Sí");
            assertThat(prueba(hoja, 0, 0).grafica().marcas()).extracting(CalibrationSheet.Marca::texto)
                    .containsExactly("0", "+2000", "−2000");
            assertThat(hoja.resumen().filas()).singleElement().satisfies(fila -> {
                assertThat(fila.errorMayor()).isEqualTo("+1230 g");
                assertThat(fila.uMayor()).isEqualTo("±210 g");
            });
            assertThat(hoja.trazabilidad()).singleElement()
                    .satisfies(patron -> assertThat(patron.incertidumbres()).containsExactly("±200 g · k = 2"));
            assertThat(hoja.incertidumbre().filas()).singleElement().satisfies(fila -> {
                assertThat(fila.u()).isEqualTo("200 g");
                assertThat(fila.resolucion()).isEqualTo("100 g");
            });
            assertThat(hoja.toString()).doesNotContain("E+").doesNotContain("10.000").doesNotContain("10 000");
        }

        @Test
        @DisplayName("con d = 0,1 g, las cargas y las lecturas con un decimal, y la presión sin separador: «1013,2 hPa»")
        void conDecimal() {
            CalibrationSheet hoja = hoja(UnaCalibracion.gramos("0.1", "0.2", "1", "2000", List.of("2000", "10000"),
                    List.of("2000.1", "9999.9")));

            // u = √(0,1² + (0,1 / 2√3)²) = 0,1041 g y U = 0,208 g, a dos cifras hacia arriba: 0,21.
            assertThat(prueba(hoja, 0, 0).filas()).extracting(CalibrationSheetComposerEdgesTest::fila)
                    .containsExactly("X1 | 2000,0 | 2000,1 | +0,10 | ±0,21 | ±1 | Sí",
                            "X2 | 10000,0 | 9999,9 | −0,10 | ±0,21 | ±1 | Sí");
            assertThat(prueba(hoja, 0, 1).descripcion()).isEqualTo("una carga de 2000,0 g en 2 posiciones");
            assertThat(prueba(hoja, 0, 1).filas()).extracting(CalibrationSheetComposerEdgesTest::fila)
                    .containsExactly("1 · Centro | 2000,0 | 2000,0 | 0,00 | ±0,21 | ±1 | Sí",
                            "2 · Esquina | 2000,0 | 2000,0 | 0,00 | ±0,21 | ±1 | Sí");
            assertThat(hoja.condiciones().presion()).isEqualTo("1013,2 hPa");
        }

        @Test
        @DisplayName("con d = 0,01 g, una lectura anotada con un decimal sale con los dos de la resolución")
        void decimalesDeLaResolucion() {
            CalibrationSheet hoja = hoja(UnaCalibracion.gramos("0.01", "0.02", "1", "100", List.of("200"),
                    List.of("200.5")));

            // u = √(0,01² + (0,01 / 2√3)²) = 0,01041 g y U = 0,0208 g: 0,021. El error, 0,5 g, a la milésima.
            assertThat(prueba(hoja, 0, 0).filas()).extracting(CalibrationSheetComposerEdgesTest::fila)
                    .containsExactly("X1 | 200,00 | 200,50 | +0,500 | ±0,021 | ±1 | Sí");
            assertThat(prueba(hoja, 0, 1).descripcion()).isEqualTo("una carga de 100,00 g en 2 posiciones");
            assertThat(hoja.parametros().get(0).meta()).startsWith("Unidad g · Resolución d = 0,01 g");
        }
    }

    @Nested
    @DisplayName("Los patrones de un parámetro")
    class Patrones {

        private UnaCalibracion conPatrones(UnaCalibracion base, int parametro,
                java.util.function.UnaryOperator<List<CalibrationStandardCopy>> cambio) {
            UUID id = base.plantilla().parametros().get(parametro).id();

            return base.conRegistro(registro -> new CalibrationRecord(registro.condiciones(), registro.parametros()
                    .stream()
                    .map(p -> p.idParametro().equals(id) ? new ParameterRecord(p.idParametro(), p.idUnidad(),
                            p.resolucion(), cambio.apply(p.patrones()), p.puntos()) : p)
                    .toList()));
        }

        @Test
        @DisplayName("un parámetro sin patrón: «Sin patrón», rayas en su incertidumbre y fuera de la trazabilidad")
        void sinPatron() {
            UnaCalibracion base = UnaCalibracion.termohigrometro().borrador();
            CalibrationSheet hoja = hoja(conPatrones(base, 0, patrones -> List.of()));

            assertThat(hoja.parametros().get(0).meta()).isEqualTo("Unidad °C · Resolución d = 0,1 °C · Sin patrón");
            assertThat(prueba(hoja, 0, 0).filas()).extracting(Fila::error, Fila::incertidumbre, Fila::conforme)
                    .containsOnly(org.assertj.core.groups.Tuple.tuple("—", "—", "—"));
            assertThat(prueba(hoja, 0, 0).grafica()).isNull();
            assertThat(hoja.incertidumbre().filas().get(0)).isEqualTo(new CalibrationSheet.FilaIncertidumbre(
                    "Temperatura", "—", "—", "—", "0,1 °C"));
            // El patrón sigue en la trazabilidad, solo con el parámetro donde se usó.
            assertThat(hoja.trazabilidad()).singleElement()
                    .satisfies(patron -> assertThat(patron.parametros()).containsExactly("Humedad relativa"));
            assertThat(hoja.estado().conformes()).isEqualTo("8 de 8 · 8 sin resultado");
        }

        @Test
        @DisplayName("ningún parámetro con patrón: la trazabilidad vacía, sin ‡ ni su nota")
        void ningunPatron() {
            UnaCalibracion base = UnaCalibracion.termohigrometro().borrador();
            CalibrationSheet hoja = hoja(conPatrones(conPatrones(base, 0, patrones -> List.of()), 1,
                    patrones -> List.of()));

            assertThat(hoja.trazabilidad()).isEmpty();
            assertThat(hoja.notasTrazabilidad()).isEmpty();
            assertThat(hoja.estado().conformes()).isEqualTo("Sin lecturas");
            assertThat(hoja.conformidad().texto()).endsWith("Con esta regla, no se calculó ningún punto.");
        }

        @Test
        @DisplayName("el mismo patrón con otro certificado en otro parámetro sale dos veces en la trazabilidad, una por"
                + " certificado")
        void unaFilaPorCertificado() {
            UnaCalibracion base = UnaCalibracion.termohigrometro().borrador();
            CalibrationSheet hoja = hoja(conPatrones(base, 1, patrones -> patrones.stream()
                    .map(p -> new CalibrationStandardCopy(p.id(), p.idUnidad(), p.desdeOrden(), p.copiado(), p.nombre(),
                            p.marca(), p.serie(), "RENOVADO-1", p.vencimiento(), p.modelo(), p.codigoInterno(),
                            p.rango(), p.resolucion(), p.fechaCalibracion(), p.empresaCalibradora(),
                            p.incertidumbre(), p.factorCobertura()))
                    .toList()));

            assertThat(hoja.trazabilidad()).hasSize(2);
            assertThat(hoja.trazabilidad()).extracting(CalibrationSheet.Patron::certificado)
                    .contains("RENOVADO-1").doesNotHaveDuplicates();
        }

        @Test
        @DisplayName("la fila de la incertidumbre lleva el patrón que decide aunque no sea el primero de la lista")
        void elQueDecideAunqueNoSeaElPrimero() {
            UnaCalibracion base = UnaCalibracion.balanza().borrador();
            CalibrationSheet hoja = hoja(conPatrones(base, 0,
                    pesas -> List.of(pesas.get(1), pesas.get(2), pesas.get(0))));

            assertThat(hoja.incertidumbre().filas()).singleElement()
                    .satisfies(fila -> assertThat(fila.patron()).isEqualTo("Pesa 5 kg ‡ SIGMA Clase M1 · CAP-1642-26"));
        }

        @Test
        @DisplayName("dos patrones, uno copiado en otra unidad: no entra, y el que queda no lleva ‡")
        void otraUnidad() {
            UnaCalibracion base = UnaCalibracion.balanza().borrador();
            CalibrationSheet hoja = hoja(conPatrones(base, 0, pesas -> {
                CalibrationStandardCopy diez = pesas.get(1);
                return List.of(pesas.get(0), new CalibrationStandardCopy(diez.id(), UUID.randomUUID(), diez.desdeOrden(),
                        diez.copiado(), diez.nombre(), diez.marca(), diez.serie(), diez.certificado(),
                        diez.vencimiento(), diez.modelo(), diez.codigoInterno(), diez.rango(), diez.resolucion(),
                        diez.fechaCalibracion(), diez.empresaCalibradora(), diez.incertidumbre(),
                        diez.factorCobertura()));
            }));

            assertThat(hoja.trazabilidad()).extracting(CalibrationSheet.Patron::nombre, CalibrationSheet.Patron::decide)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("Pesa 5 kg", false));
            assertThat(hoja.notasTrazabilidad()).isEmpty();
            assertThat(hoja.parametros().get(0).meta()).endsWith("· Patrón: pesa 5 kg SIGMA Clase M1");
            assertThat(hoja.incertidumbre().filas()).singleElement()
                    .satisfies(fila -> assertThat(fila.patron()).isEqualTo("Pesa 5 kg SIGMA Clase M1 · CAP-1642-26"));
        }
    }

    @Nested
    @DisplayName("Un informe cerrado")
    class Cerrado {

        @Test
        @DisplayName("imprime lo congelado tal cual, sin recalcular ni redondear, aunque calcular hoy diera otra cosa")
        void loCongelado() {
            UnaCalibracion base = UnaCalibracion.termohigrometro();
            ReportDocument congelado = base.ejemplo().vista().documento();
            assertThat(congelado.resultadosCalibracion()).isNotNull();

            CalibrationSheet hoja = cerrado(base, UnaCalibracion.conPrimerPuntoAlterado(congelado));

            // «1.234» con una U de «0.5» no sale de ningún cálculo: es el texto congelado, con la coma y el signo.
            assertThat(prueba(hoja, 0, 0).filas()).extracting(CalibrationSheetComposerEdgesTest::fila).containsExactly(
                    "X1 | 19,4 | 20,4 | +1,234 | ±0,5 | ±3 | Sí *",
                    "X2 | 19,3 | 20,4 | +1,10 | ±0,31 | ±3 | Sí",
                    "X3 | 21,4 | 22,4 | +1,00 | ±0,31 | ±3 | Sí",
                    "X4 | 24,1 | 25,5 | +1,40 | ±0,31 | ±3 | Sí",
                    "X5 | 19,8 | 20,8 | +1,00 | ±0,31 | ±3 | Sí");
            // Lo que se cuenta también sale de lo congelado: el * de más.
            assertThat(hoja.estado().conformes()).isEqualTo("16 de 16");
            assertThat(hoja.estado().marcados()).isEqualTo("8 con *");
            assertThat(hoja.borrador()).isFalse();
        }

        @Test
        @DisplayName("si la plantilla cambió después del cierre, imprime la que congeló el documento")
        void plantillaCambiada() {
            UnaCalibracion base = UnaCalibracion.termohigrometro();
            ReportDocument congelado = base.ejemplo().vista().documento();

            // La plantilla de hoy dice otra cosa —un EMP de 0,5 °C haría «No» de todos los puntos—, y no se pide.
            CalibrationSheet hoja = cerrado(base, congelado);

            assertThat(prueba(hoja, 0, 0).filas()).extracting(Fila::emp).containsOnly("±3");
            assertThat(prueba(hoja, 0, 0).filas()).extracting(Fila::incertidumbre).containsOnly("±0,31");
            assertThat(hoja.estado().conformes()).isEqualTo("16 de 16");
        }

        @Test
        @DisplayName("uno cerrado en la versión 3, sin resultados congelados, se calcula con la plantilla que congeló")
        void version3() {
            UnaCalibracion base = UnaCalibracion.termohigrometro();
            // El documento con la plantilla y sin resultados: lo que escribía el cierre antes de congelarlos.
            ReportDocument version3 = base.documento();
            assertThat(version3.calibracion()).isNotNull();
            assertThat(version3.resultadosCalibracion()).isNull();

            CalibrationSheet hoja = cerrado(base, version3);

            // Con la plantilla congelada en el documento: la de hoy no se pide (sinPlantillaDeHoy lanzaría).
            assertThat(prueba(hoja, 0, 0).filas()).extracting(Fila::incertidumbre).containsOnly("±0,31");
            assertThat(hoja.estado().conformes()).isEqualTo("16 de 16");
            assertThat(hoja.estado().marcados()).isEqualTo("7 con *");
            assertThat(hoja.trazabilidad()).singleElement()
                    .satisfies(patron -> assertThat(patron.vence()).isEqualTo("vence 10 nov 2026"));
        }
    }

    @Nested
    @DisplayName("La aclaración del informe de calibración (V73)")
    class Aclaracion {

        private static final String TEXTO = "Los resultados describen el equipo el día de la calibración.";

        @Test
        @DisplayName("sale la de la empresa, en un informe cerrado y en un borrador")
        void laDeLaEmpresa() {
            UnaCalibracion cerrado = UnaCalibracion.termohigrometro();
            cerrado.aclaracionCalibracion = TEXTO;
            UnaCalibracion borrador = UnaCalibracion.balanza().borrador();
            borrador.aclaracionCalibracion = TEXTO;

            assertThat(hoja(cerrado).aclaracion()).isEqualTo(TEXTO);
            assertThat(hoja(borrador).aclaracion()).isEqualTo(TEXTO);
        }

        @Test
        @DisplayName("sin la de la empresa no sale ninguna, tampoco la del informe técnico")
        void sinLaDeLaEmpresa() {
            CalibrationSheet hoja = hoja(UnaCalibracion.termohigrometro());

            assertThat(hoja.aclaracion()).isNull();
            assertThat(hoja.toString()).doesNotContain("Mantenimiento realizado bajo el protocolo de la empresa.");
        }

        @Test
        @DisplayName("un documento congelado antes de V73, sin la clave y con la aclaración del informe técnico, no"
                + " imprime ninguna")
        void congeladoAntesDeV73() {
            UnaCalibracion base = UnaCalibracion.termohigrometro();
            base.aclaracionCalibracion = TEXTO;
            ReportDocument hoy = base.ejemplo().vista().documento();
            // Como lo guarda la persistencia, menos la clave que V73 añadió.
            JsonMapper json = JsonMapper.builder().build();
            JsonNode arbol = json.readTree(json.writeValueAsString(hoy));
            ((ObjectNode) arbol.get("empresa")).remove("aclaracionCalibracion");
            ReportDocument anterior = json.treeToValue(arbol, ReportDocument.class);
            assertThat(anterior.empresa().aclaracion()).isEqualTo("Mantenimiento realizado bajo el protocolo de la"
                    + " empresa.");
            assertThat(anterior.empresa().aclaracionCalibracion()).isNull();

            CalibrationSheet hoja = cerrado(base, anterior);

            assertThat(hoja.aclaracion()).isNull();
            assertThat(hoja.toString()).doesNotContain("Mantenimiento realizado bajo el protocolo de la empresa.")
                    .doesNotContain(TEXTO);
        }
    }
}

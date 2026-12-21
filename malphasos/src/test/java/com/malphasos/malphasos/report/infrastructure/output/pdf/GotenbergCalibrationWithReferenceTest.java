package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationColumnsFit;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.ClosingAtBottom;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergDelCompose;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * La repetibilidad con algún punto libre y el patrón leído una vez por punto (2026-12-16, maquetas Gen-TH-2 y Gen-TH-3)
 * en el Chromium de Gotenberg: el termohigrómetro de las maquetas —cinco puntos de exactitud y tres de repetibilidad de
 * diez lecturas— ocupa una hoja por parámetro; con lecturas anchas, «−10,25» o «1013,25», las lecturas y los resultados
 * no se montan; lo que el servidor estima no se queda corto frente a lo que Chromium pide; una tabla de lecturas que no
 * cabe ni en una hoja vacía se parte con la fila del patrón en cada trozo y los resultados en el último; y una balanza con
 * puntos libres, en columnas o apilada, no se sale ni se encoge.
 */
@Testcontainers
class GotenbergCalibrationWithReferenceTest {

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

    private static CalibrationHtmlRenderer renderer;
    private static GotenbergPdfConverter conversor;
    private static GotenbergReportPdfAdapter adaptador;

    /** Por cada bloque con la fila de la referencia: el reparto de la rejilla, las lecturas, los resultados y la gráfica. */
    private static final String GUION = "<pre id='medidas' style='font-size:8px;white-space:pre-wrap'></pre><script>"
            + "window.addEventListener('load',function(){var out=[];"
            + "var r=function(e){return e.getBoundingClientRect();};"
            + "var pide=function(e){var k=e.cloneNode(true);k.style.width='max-content';k.style.position='absolute';"
            + "e.parentNode.appendChild(k);var v=r(k).width;k.remove();return v;};"
            + "document.querySelectorAll('[data-con-referencia]').forEach(function(g){"
            + "var l=g.querySelector('[data-lecturas-con-referencia]'),s=g.querySelector('[data-resultados]'),"
            + "c=g.querySelector('[data-cola]'),f=g.querySelector('figure svg');"
            + "out.push('MEDIDA rejilla='+getComputedStyle(g).gridTemplateColumns.replace(/ /g,'|')"
            + "+' lecturas='+r(l).width+' lecturasPide='+pide(l)+' lecturasDer='+r(l).right"
            + "+' resultados='+r(s).width+' resultadosPide='+pide(s)+' colaIzq='+r(c).left+' colaDer='+r(c).right"
            + "+' grafica='+(f?r(f).width:0)+' graficaAlto='+(f?r(f).height:0)+' graficaIzq='+(f?r(f).left:99999)"
            + "+' bloqueDer='+r(g).right);});"
            + "document.getElementById('medidas').textContent=out.join(' ');});</script></body>";

    private static final Pattern MEDIDA = Pattern.compile("MEDIDA rejilla=(\\S+) lecturas=(\\S+) lecturasPide=(\\S+)"
            + " lecturasDer=(\\S+) resultados=(\\S+) resultadosPide=(\\S+) colaIzq=(\\S+) colaDer=(\\S+)"
            + " grafica=(\\S+) graficaAlto=(\\S+) graficaIzq=(\\S+) bloqueDer=(\\S+)");

    /** El cuerpo de la hoja: la carta de 816 menos 48 a cada lado. */
    private static final double DERECHA = 816 - 48;

    /**
     * Nada de una prueba pasa del borde derecho del cuerpo, y en cada rejilla ningún hijo pisa al siguiente, ninguna
     * tabla sale del hijo que la lleva y ninguna celda desborda su texto.
     */
    private static final String SOLAPES = """
            <script>
            window.addEventListener('load', function () {
              var malos = [];
              var fuera = document.querySelectorAll('[data-prueba] section table, [data-prueba] section figure,'
                + ' [data-prueba] section svg, [data-prueba] section td, [data-prueba] section th');
              for (var f = 0; f < fuera.length; f++) {
                var caja = fuera[f].getBoundingClientRect();
                if (caja.width > 0 && caja.right > %s + 0.5) { malos.push('fuera' + f + ':' + Math.round(caja.right)); }
              }
              var rejillas = document.querySelectorAll('.cg-lado, .cg-plato, .cg-apilada__lado, .cg-rep-a, .cg-v');
              function hijoDe(el, rejilla) { while (el.parentElement !== rejilla) { el = el.parentElement; } return el; }
              for (var r = 0; r < rejillas.length; r++) {
                var rejilla = rejillas[r];
                var borde = rejilla.getBoundingClientRect();
                var hijos = [];
                for (var i = 0; i < rejilla.children.length; i++) {
                  if (rejilla.children[i].getBoundingClientRect().width > 0) { hijos.push(rejilla.children[i]); }
                }
                for (var i = 0; i < hijos.length; i++) {
                  var a = hijos[i].getBoundingClientRect();
                  if (a.right > borde.right + 0.5) { malos.push('r' + r + 'h' + i + 'sale'); }
                  if (i + 1 < hijos.length && a.right > hijos[i + 1].getBoundingClientRect().left + 0.5) {
                    malos.push('r' + r + 'h' + i + 'pisa');
                  }
                }
                var tablas = rejilla.querySelectorAll('table');
                for (var t = 0; t < tablas.length; t++) {
                  var suyo = hijoDe(tablas[t], rejilla).getBoundingClientRect();
                  if (tablas[t].getBoundingClientRect().right > suyo.right + 0.5) {
                    malos.push('r' + r + 't' + t + 'ancha');
                  }
                  var celdas = tablas[t].querySelectorAll('td, th');
                  for (var c = 0; c < celdas.length; c++) {
                    if (celdas[c].scrollWidth > celdas[c].clientWidth + 1) {
                      malos.push('r' + r + 't' + t + 'desborda');
                      break;
                    }
                  }
                }
              }
              var p = document.createElement('p');
              p.textContent = 'SOLAPES:' + rejillas.length + ':' + (malos.length ? malos.slice(0, 12).join(' ') : 'ninguno')
                + ':FIN';
              document.body.insertBefore(p, document.body.firstChild);
            });
            </script>
            """.formatted(DERECHA);

    /** Lo medido en un bloque con la fila de la referencia. */
    record Medida(String rejilla, double lecturas, double lecturasPide, double lecturasDer, double resultados,
            double resultadosPide, double colaIzq, double colaDer, double grafica, double graficaAlto,
            double graficaIzq, double bloqueDer) {

        double columna(int indice) {
            return Double.parseDouble(rejilla.split("\\|")[indice].replace("px", ""));
        }

        /** Nada se sale de su sitio ni se monta sobre lo de al lado. */
        void sinMontarse() {
            assertThat(lecturasPide).as("las lecturas caben en su columna").isLessThanOrEqualTo(lecturas + 0.5);
            assertThat(resultadosPide).as("los resultados caben en la suya").isLessThanOrEqualTo(resultados + 0.5);
            assertThat(lecturasDer).as("las lecturas no llegan a los resultados").isLessThanOrEqualTo(colaIzq);
            assertThat(colaIzq + resultados).as("los resultados no se salen").isLessThanOrEqualTo(colaDer + 0.5);
            assertThat(graficaIzq + grafica).as("la gráfica no se sale de su columna").isLessThanOrEqualTo(colaDer + 0.5);
            assertThat(colaDer).as("nada se sale de la hoja").isLessThanOrEqualTo(bloqueDer + 0.5);
        }
    }

    private static SpringTemplateEngine motor() {
        ClassLoaderTemplateResolver plantillas = new ClassLoaderTemplateResolver();
        plantillas.setPrefix("templates/");
        plantillas.setSuffix(".html");
        plantillas.setTemplateMode(TemplateMode.HTML);
        plantillas.setCharacterEncoding("UTF-8");
        SpringTemplateEngine motor = new SpringTemplateEngine();
        motor.setTemplateResolver(plantillas);

        return motor;
    }

    @BeforeAll
    static void conectar() {
        renderer = new CalibrationHtmlRenderer(motor(), "http://localhost:5173", new PoweredByMark("9.8.7"));
        conversor = new GotenbergPdfConverter("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000));
        adaptador = new GotenbergReportPdfAdapter(
                new PrintableReportRenderer(new ReportHtmlRenderer(motor(), "http://localhost:5173",
                        new PoweredByMark("9.8.7")), renderer),
                conversor);
    }

    private static CalibrationSheet hoja(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());
    }

    private static Prueba repetibilidad(CalibrationSheet hoja) {
        return hoja.parametros().get(0).pruebas().stream().filter(Prueba::repetibilidad).findFirst().orElseThrow();
    }

    /** El termohigrómetro de las maquetas, de termometría. */
    private static UnaCalibracion termohigrometro() {
        return UnaCalibracion.termohigrometro()
                .conPlantilla(p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.TERMOMETRIA));
    }

    private static List<Medida> medir(CalibrationSheet hoja) {
        byte[] pdf = conversor.convert(renderer.render(hoja).replace("</body>", GUION));
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            String texto = new PDFTextStripper().getText(documento).replaceAll("\\s+", " ");
            List<Medida> medidas = new ArrayList<>();
            Matcher m = MEDIDA.matcher(texto);
            while (m.find()) {
                medidas.add(new Medida(m.group(1), n(m, 2), n(m, 3), n(m, 4), n(m, 5), n(m, 6), n(m, 7), n(m, 8),
                        n(m, 9), n(m, 10), n(m, 11), n(m, 12)));
            }

            return medidas;
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    private static String solapes(CalibrationSheet hoja) {
        Matcher m = Pattern.compile("SOLAPES:(.*?):FIN").matcher(String.join("",
                paginas(conversor.convert(renderer.render(hoja).replace("</body>", SOLAPES + "</body>")))));
        assertThat(m.find()).as("el guion de los solapes respondió").isTrue();

        return m.group(1);
    }

    private static double n(Matcher m, int grupo) {
        return Double.parseDouble(m.group(grupo));
    }

    /** Lo estimado por el servidor no se queda corto frente a lo que Chromium pide. */
    private static void estimaDeMas(Prueba prueba, Medida medida) {
        assertThat(CalibrationColumnsFit.lecturasConReferencia(prueba.columnas()))
                .isGreaterThanOrEqualTo(medida.lecturasPide());
        assertThat(CalibrationColumnsFit.resultadosConReferencia(prueba.columnas()))
                .isGreaterThanOrEqualTo(medida.resultadosPide());
    }

    /** El termohigrómetro de las maquetas con este patrón y estas lecturas del equipo en cada punto de temperatura. */
    private static UnaCalibracion conLecturas(String patron, String equipo) {
        UnaCalibracion base = termohigrometro();
        UnaCalibracion anchas = base;
        for (CalibrationSnapshot.Point punto : base.plantilla().parametros().get(0).pruebas().get(1).puntos()) {
            String[] diez = new String[10];
            Arrays.fill(diez, equipo);
            anchas = anchas.conLecturas(punto.id(), diez).conLecturaPatron(punto.id(), patron);
        }

        return anchas;
    }

    @Test
    @DisplayName("el termohigrómetro de la maqueta: las lecturas en 360, los resultados al lado y la gráfica de 340 × 200"
            + " debajo, sin montarse")
    void laMaqueta() {
        CalibrationSheet hoja = hoja(termohigrometro());
        List<Medida> medidas = medir(hoja);

        assertThat(medidas).as("un bloque por parámetro").hasSize(2);
        Medida temperatura = medidas.get(0);
        assertThat(temperatura.columna(0)).isEqualTo(360);
        assertThat(temperatura.columna(1)).isEqualTo(340);
        assertThat(temperatura.grafica()).isEqualTo(340);
        assertThat(temperatura.graficaAlto()).isEqualTo(200);
        temperatura.sinMontarse();
        medidas.get(1).sinMontarse();
        estimaDeMas(repetibilidad(hoja), temperatura);
    }

    @Test
    @DisplayName("con «−10,25» y con «1013,25» en el patrón y en las lecturas, o con «−1013,25» solo en el patrón, nada"
            + " se monta, y la estimación no se queda corta")
    void lecturasAnchas() {
        // El último, con el patrón más ancho que las lecturas: la columna la decide su valor en negrita.
        for (String[] lecturas : List.of(new String[] {"-10.25", "-10.20"}, new String[] {"1013.25", "1013.30"},
                new String[] {"-1013.25", "1.5"})) {
            CalibrationSheet hoja = hoja(conLecturas(lecturas[0], lecturas[1]));
            assertThat(repetibilidad(hoja).columnas().referencia()).as("%s con su fila", lecturas[0]).isEqualTo("Patrón");
            assertThat(repetibilidad(hoja).largos()).as("%s a lo ancho", lecturas[0]).isFalse();

            Medida medida = medir(hoja).get(0);

            medida.sinMontarse();
            estimaDeMas(repetibilidad(hoja), medida);
        }
    }

    // ---------------------------------------------------------------------------------------------- las hojas

    private static List<String> paginas(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            List<String> paginas = new ArrayList<>();
            for (int pagina = 1; pagina <= documento.getNumberOfPages(); pagina++) {
                PDFTextStripper texto = new PDFTextStripper();
                texto.setStartPage(pagina);
                texto.setEndPage(pagina);
                paginas.add(texto.getText(documento).replaceAll("\\s+", ""));
            }

            return paginas;
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    private static List<Integer> donde(List<String> paginas, String texto) {
        String buscado = texto.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        List<Integer> donde = new ArrayList<>();
        for (int i = 0; i < paginas.size(); i++) {
            if (paginas.get(i).toLowerCase(Locale.ROOT).contains(buscado)) {
                donde.add(i + 1);
            }
        }

        return donde;
    }

    /** Hasta dónde llega el texto de una página por encima del pie, en píxeles CSS desde arriba. */
    private static double fondoDelTexto(byte[] pdf, int pagina) {
        double pie = 11 * 96 - 30;
        double[] fondo = {0};
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            PDFTextStripper texto = new PDFTextStripper() {
                @Override
                protected void writeString(String linea, List<TextPosition> letras) {
                    for (TextPosition letra : letras) {
                        double y = letra.getYDirAdj() * 96 / 72;
                        if (y < pie) {
                            fondo[0] = Math.max(fondo[0], y);
                        }
                    }
                }
            };
            texto.setStartPage(pagina);
            texto.setEndPage(pagina);
            texto.getText(documento);

            return fondo[0];
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    /** Donde empieza el pie, en puntos desde arriba: la carta mide 792 y el margen del pie, 30 px. */
    private static final double INICIO_DEL_PIE = 11 * 72 - 30 * 0.75;

    /**
     * El ancho más pequeño, en píxeles CSS, de una cifra de las páginas de los parámetros, sin el pie: 6,82 a 12 px con
     * {@code tabular-nums} (medido en Gotenberg); si Chromium encoge la hoja, miden menos.
     */
    static double cifraMasPequena(byte[] pdf, int desde, int hasta) {
        double[] menor = {Double.MAX_VALUE};
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            PDFTextStripper texto = new PDFTextStripper() {
                @Override
                protected void writeString(String linea, List<TextPosition> letras) {
                    // El pie lleva cifras proporcionales: no es de la tabla. Desde el 2026-12-20 lleva también la marca
                    // «Powered by MalphasOS» con su versión, que el lector da en palabras sueltas: se deja fuera todo lo
                    // que cae en el margen de abajo, el del pie.
                    if (linea.contains("Página")) {
                        return;
                    }
                    for (TextPosition letra : letras) {
                        if (letra.getYDirAdj() > INICIO_DEL_PIE) {
                            continue;
                        }
                        if (Character.isDigit(letra.getUnicode().charAt(0))) {
                            menor[0] = Math.min(menor[0], letra.getWidthDirAdj() * 96 / 72);
                        }
                    }
                }
            };
            texto.setStartPage(desde);
            texto.setEndPage(hasta < 1 ? documento.getNumberOfPages() + hasta : hasta);
            texto.getText(documento);

            return menor[0];
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    @Test
    @DisplayName("cinco puntos de exactitud y tres de repetibilidad de diez lecturas: una hoja por parámetro, sin partir"
            + " nada, con la fila del patrón y la media del equipo")
    void unaHojaPorParametro() {
        byte[] pdf = adaptador.render(hoja(termohigrometro()));
        List<String> paginas = paginas(pdf);

        assertThat(paginas).hasSize(4);
        assertThat(donde(paginas, "1 · Temperatura")).containsExactly(2);
        assertThat(donde(paginas, "2 · Humedad relativa")).containsExactly(3);
        assertThat(donde(paginas, "Patrón 19,4 21,4 19,8")).containsExactly(2);
        assertThat(donde(paginas, "Patrón 53 50 48")).containsExactly(3);
        assertThat(donde(paginas, "Media del equipo")).containsExactly(2, 3);
        assertThat(donde(paginas, "el patrón una vez y 10 lecturas del equipo por punto")).containsExactly(2, 3);
        assertThat(donde(paginas, "3 de 3 conformes")).containsExactly(2, 3);
        assertThat(donde(paginas, "(continuación)")).isEmpty();
        assertThat(donde(paginas, "en la repetibilidad la de la media de las lecturas (s / √n)")).containsExactly(4);
        // Alturas normales: el parámetro acaba bastante antes del pie.
        assertThat(fondoDelTexto(pdf, 2)).isLessThanOrEqualTo(900);
        assertThat(fondoDelTexto(pdf, 3)).isLessThanOrEqualTo(900);
        assertThat(cifraMasPequena(pdf, 2, -1)).isCloseTo(6.82, within(0.05));
        ClosingAtBottom.Posicion cierre = ClosingAtBottom.posicion(pdf, CalibrationHtmlRenderer.CIERRE).orElseThrow();
        assertThat(cierre.pagina()).isEqualTo(4);
        assertThat(cierre.base()).isCloseTo(CalibrationHtmlRenderer.CIERRE.baseObjetivo(), within(2.0));
    }

    @Test
    @DisplayName("una tabla de lecturas que no cabe ni en una hoja vacía se parte entre lecturas: la fila del patrón en"
            + " cada trozo, «(continuación)» en los que siguen, y los resultados, la nota y la gráfica solo en el último")
    void lecturasPartidas() {
        // Ochenta lecturas: más de las que admite una calibración, forzadas para que la tabla no quepa.
        UnaCalibracion base = termohigrometro().conPlantilla(p -> UnaCalibracion.cambiarPruebas(p,
                CalibrationSnapshot.Test.REPETIBILIDAD, t -> new CalibrationSnapshot.Test(t.id(), t.forma(), 80,
                        t.carga(), t.puntos())));
        UnaCalibracion larga = base;
        for (CalibrationSnapshot.Point punto : base.plantilla().parametros().get(0).pruebas().get(1).puntos()) {
            String[] ochenta = new String[80];
            Arrays.fill(ochenta, "20.5");
            larga = larga.conLecturas(punto.id(), ochenta);
        }
        assertThat(repetibilidad(hoja(larga)).columnas().referencia()).isEqualTo("Patrón");

        List<String> paginas = paginas(adaptador.render(hoja(larga)));

        // Las de la temperatura: la humedad, que también pide ochenta, empieza en su propia hoja.
        int humedad = donde(paginas, "2 · Humedad relativa").get(0);
        List<Integer> conLecturas = donde(paginas, "LecturaX1X2X3").stream().filter(p -> p < humedad).toList();
        assertThat(conLecturas).as("se partió").hasSizeGreaterThan(1);
        int ultima = conLecturas.get(conLecturas.size() - 1);
        for (int pagina : conLecturas) {
            assertThat(paginas.get(pagina - 1)).as("la fila del patrón en la hoja %d", pagina)
                    .contains("LecturaX1X2X3Patrón19,421,419,8");
        }
        for (int pagina : conLecturas.subList(1, conLecturas.size())) {
            assertThat(paginas.get(pagina - 1)).as("la hoja %d", pagina)
                    .containsIgnoringCase("Temperatura·Repetibilidad(continuación)");
        }
        for (int pagina : conLecturas.subList(0, conLecturas.size() - 1)) {
            assertThat(paginas.get(pagina - 1)).as("la hoja %d", pagina).doesNotContain("Mediadelequipo")
                    .doesNotContain("3de3conformes");
        }
        assertThat(donde(paginas, "Media del equipo").stream().filter(p -> p < humedad).toList())
                .containsExactly(ultima);
        assertThat(paginas.get(ultima - 1)).contains("3de3conformes");
    }

    // ---------------------------------------------------------------------------------------------- otras formas

    @Test
    @DisplayName("una balanza calibrada con puntos libres: la fila del patrón, nada se monta y la letra mide 12 px")
    void balanzaConPuntosLibres() {
        CalibrationSheet hoja = hoja(UnaCalibracion.bascula().conRepetibilidadLibre("39.9", "79.9", "119.9"));
        Prueba prueba = repetibilidad(hoja);
        assertThat(prueba.columnas().referencia()).isEqualTo("Patrón");
        assertThat(prueba.largos()).isFalse();

        Medida medida = medir(hoja).get(0);
        medida.sinMontarse();
        estimaDeMas(prueba, medida);
        assertThat(solapes(hoja)).endsWith(":ninguno");
        byte[] pdf = adaptador.render(hoja);
        assertThat(cifraMasPequena(pdf, 2, -1)).isCloseTo(6.82, within(0.05));
        assertThat(donde(paginas(pdf), "Patrón 39,9 79,9 119,9")).hasSize(1);
    }

    @Test
    @DisplayName("un nominal mezclado con puntos libres: la fila dice «Referencia» y cada valor de cuál es, sin montarse")
    void mezcla() {
        UnaCalibracion base = termohigrometro();
        CalibrationSnapshot.Point primero = base.plantilla().parametros().get(0).pruebas().get(1).puntos().get(0);
        UnaCalibracion mezcla = base.conPlantilla(p -> UnaCalibracion.cambiarPruebas(p,
                CalibrationSnapshot.Test.REPETIBILIDAD, t -> new CalibrationSnapshot.Test(t.id(), t.forma(),
                        t.repeticiones(), t.carga(), t.puntos().stream()
                                .map(punto -> punto.id().equals(primero.id())
                                        ? new CalibrationSnapshot.Point(punto.id(), punto.orden(), new BigDecimal("20.5"),
                                                null, punto.emp(), false)
                                        : punto)
                                .toList()))).conLecturaPatron(primero.id(), null);
        CalibrationSheet hoja = hoja(mezcla);
        assertThat(repetibilidad(hoja).columnas().referencia()).isEqualTo("Referencia");

        Medida medida = medir(hoja).get(0);
        medida.sinMontarse();
        estimaDeMas(repetibilidad(hoja), medida);
        assertThat(solapes(hoja)).endsWith(":ninguno");
        assertThat(donde(paginas(adaptador.render(hoja)), "Referencia 20,5 nominal 21,4 patrón 19,8 patrón"))
                .hasSize(1);
    }

    @Test
    @DisplayName("una balanza de 0,000001 g con puntos libres: no cabe a lo ancho y se apila con «Patrón» en su columna,"
            + " sin salirse, sin montarse y con la letra a 12 px")
    void largosConPatron() {
        CalibrationSheet hoja = hoja(UnaCalibracion.repetibilidadEnGramos("0.000001", "0.000003", "0.00001",
                List.of("500", "800", "1000")).conRepetibilidadLibre("499.999999", "799.999999", "999.999999"));
        Prueba prueba = repetibilidad(hoja);
        assertThat(prueba.largos()).isTrue();
        assertThat(prueba.columnas().referencia()).isEqualTo("Patrón");
        assertThat(prueba.grafica().ancho()).isEqualTo(CalibrationSheet.Grafica.ANCHO);

        assertThat(solapes(hoja)).endsWith(":ninguno");
        byte[] pdf = adaptador.render(hoja);
        assertThat(cifraMasPequena(pdf, 2, -1)).isCloseTo(6.82, within(0.05));
        assertThat(String.join("", paginas(pdf))).contains("499,999999").contains("ResultadoPatrónMedia");
    }

    @Test
    @DisplayName("la apilada con «Referencia»: una balanza de 0,000001 g con un nominal y dos puntos libres no cabe a lo"
            + " ancho, se apila con «Referencia» y cada valor dice de cuál es, sin salirse, sin montarse y a 12 px (QA)")
    void largosConReferencia() {
        UnaCalibracion libres = UnaCalibracion.repetibilidadEnGramos("0.000001", "0.000003", "0.00001",
                List.of("500", "800", "1000")).conRepetibilidadLibre(null, "799.999999", "-999.999999");
        CalibrationSnapshot.Point primero = libres.plantilla().parametros().get(0).pruebas().get(0).puntos().get(0);
        UnaCalibracion mezcla = libres.conPlantilla(p -> UnaCalibracion.cambiarPruebas(p,
                CalibrationSnapshot.Test.REPETIBILIDAD, t -> new CalibrationSnapshot.Test(t.id(), t.forma(),
                        t.repeticiones(), t.carga(), t.puntos().stream()
                                .map(punto -> punto.id().equals(primero.id())
                                        ? new CalibrationSnapshot.Point(punto.id(), punto.orden(), new BigDecimal("500"),
                                                null, punto.emp(), false)
                                        : punto)
                                .toList())));
        CalibrationSheet hoja = hoja(mezcla);
        Prueba prueba = repetibilidad(hoja);
        assertThat(prueba.largos()).isTrue();
        assertThat(prueba.columnas().referencia()).isEqualTo("Referencia");
        assertThat(prueba.columnaReferencia()).isEqualTo("Referencia");
        assertThat(prueba.columnas().cargas()).extracting(CalibrationSheet.Columnas.Carga::tipoReferencia)
                .containsExactly("nominal", "patrón", "patrón");
        assertThat(prueba.grafica().ancho()).isEqualTo(CalibrationSheet.Grafica.ANCHO);

        assertThat(solapes(hoja)).endsWith(":ninguno");
        byte[] pdf = adaptador.render(hoja);
        assertThat(cifraMasPequena(pdf, 2, -1)).as("el ancho de una cifra, en px").isCloseTo(6.82, within(0.05));
        String texto = String.join("", paginas(pdf));
        assertThat(texto).contains("Referencia").contains("−999,999999").contains("799,999999").contains("nominal")
                .contains("patrón");
    }

    @Test
    @DisplayName("lecturas estrechas y resultados anchos: el diseño de las balanzas con nominales cabría, pero con la"
            + " fila del patrón y los resultados al lado no; se apila, y nada se sale ni se monta (QA)")
    void decideConLaFilaDelPatron() {
        CalibrationSheet hoja = hoja(UnaCalibracion.repetibilidadEnGramos("0.1", "0.3", "123.456789",
                List.of("500", "800", "1000")).conRepetibilidadLibre("499.9", "799.9", "999.9"));
        Prueba prueba = repetibilidad(hoja);
        assertThat(CalibrationColumnsFit.cabe(prueba.columnas())).as("con la regla de los nominales cabría").isTrue();
        assertThat(CalibrationColumnsFit.cabeConReferencia(prueba.columnas())).isFalse();
        assertThat(prueba.largos()).as("se apila").isTrue();
        assertThat(prueba.columnas().referencia()).isEqualTo("Patrón");

        assertThat(solapes(hoja)).endsWith(":ninguno");
    }
}

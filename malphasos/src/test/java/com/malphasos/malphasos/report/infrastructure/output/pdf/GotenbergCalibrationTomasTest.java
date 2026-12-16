package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationColumnsFit;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.ClosingAtBottom;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergDelCompose;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.ArrayList;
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
 * La repetibilidad con el patrón en cada toma (2026-12-15) en el Chromium de Gotenberg: el termohigrómetro de las
 * maquetas Gen-TH-2 y Gen-TH-3 —diez tomas, cinco puntos de exactitud y tres de repetibilidad— ocupa una hoja por
 * parámetro; con lecturas anchas, «−10,25» o «1013,25», las tomas y los resultados no se montan; lo que el servidor
 * estima no se queda corto frente a lo que Chromium pide; y una tabla de tomas que no cabe ni en una hoja vacía se parte
 * entre tomas con los resultados, la nota y la gráfica en el último trozo, con el guion de paginación de siempre.
 */
@Testcontainers
class GotenbergCalibrationTomasTest {

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

    private static CalibrationHtmlRenderer renderer;
    private static GotenbergPdfConverter conversor;
    private static GotenbergReportPdfAdapter adaptador;

    /** Por cada bloque de tomas: el reparto de la rejilla, la tabla de tomas, los resultados y la gráfica. */
    private static final String GUION = "<pre id='medidas' style='font-size:8px;white-space:pre-wrap'></pre><script>"
            + "window.addEventListener('load',function(){var out=[];"
            + "var r=function(e){return e.getBoundingClientRect();};"
            + "var pide=function(e){var k=e.cloneNode(true);k.style.width='max-content';k.style.position='absolute';"
            + "e.parentNode.appendChild(k);var v=r(k).width;k.remove();return v;};"
            + "document.querySelectorAll('[data-tomas]').forEach(function(g){"
            + "var l=g.querySelector('[data-lecturas-tomas]'),s=g.querySelector('[data-resultados]'),"
            + "c=g.querySelector('[data-cola]'),f=g.querySelector('figure svg');"
            + "out.push('MEDIDA rejilla='+getComputedStyle(g).gridTemplateColumns.replace(/ /g,'|')"
            + "+' tomas='+r(l).width+' tomasPide='+pide(l)+' tomasDer='+r(l).right"
            + "+' resultados='+r(s).width+' resultadosPide='+pide(s)+' colaIzq='+r(c).left+' colaDer='+r(c).right"
            + "+' grafica='+(f?r(f).width:0)+' graficaAlto='+(f?r(f).height:0)+' graficaIzq='+(f?r(f).left:99999)"
            + "+' bloqueDer='+r(g).right);});"
            + "document.getElementById('medidas').textContent=out.join(' ');});</script></body>";

    private static final Pattern MEDIDA = Pattern.compile("MEDIDA rejilla=(\\S+) tomas=(\\S+) tomasPide=(\\S+)"
            + " tomasDer=(\\S+) resultados=(\\S+) resultadosPide=(\\S+) colaIzq=(\\S+) colaDer=(\\S+)"
            + " grafica=(\\S+) graficaAlto=(\\S+) graficaIzq=(\\S+) bloqueDer=(\\S+)");

    /** Lo medido en un bloque de tomas. */
    record Medida(String rejilla, double tomas, double tomasPide, double tomasDer, double resultados,
            double resultadosPide, double colaIzq, double colaDer, double grafica, double graficaAlto,
            double graficaIzq, double bloqueDer) {

        double columna(int indice) {
            return Double.parseDouble(rejilla.split("\\|")[indice].replace("px", ""));
        }

        /** Nada se sale de su sitio ni se monta sobre lo de al lado. */
        void sinMontarse() {
            assertThat(tomasPide).as("las tomas caben en su columna").isLessThanOrEqualTo(tomas + 0.5);
            assertThat(resultadosPide).as("los resultados caben en la suya").isLessThanOrEqualTo(resultados + 0.5);
            assertThat(tomasDer).as("las tomas no llegan a los resultados").isLessThanOrEqualTo(colaIzq);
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
        renderer = new CalibrationHtmlRenderer(motor(), "http://localhost:5173");
        conversor = new GotenbergPdfConverter("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000));
        adaptador = new GotenbergReportPdfAdapter(
                new PrintableReportRenderer(new ReportHtmlRenderer(motor(), "http://localhost:5173"), renderer),
                conversor);
    }

    private static CalibrationSheet hoja(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());
    }

    private static Prueba repetibilidad(CalibrationSheet hoja) {
        return hoja.parametros().get(0).pruebas().stream().filter(Prueba::repetibilidad).findFirst().orElseThrow();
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

    private static double n(Matcher m, int grupo) {
        return Double.parseDouble(m.group(grupo));
    }

    /** Lo estimado por el servidor no se queda corto frente a lo que Chromium pide. */
    private static void estimaDeMas(Prueba prueba, Medida medida) {
        assertThat(CalibrationColumnsFit.lecturas(prueba.tomas())).isGreaterThanOrEqualTo(medida.tomasPide());
        assertThat(CalibrationColumnsFit.resultados(prueba.tomas())).isGreaterThanOrEqualTo(medida.resultadosPide());
    }

    /** El termohigrómetro de las maquetas con estas lecturas en las diez tomas de cada punto de temperatura. */
    private static UnaCalibracion conLecturas(String patron, String equipo) {
        UnaCalibracion base = UnaCalibracion.termohigrometroPorToma();
        UnaCalibracion anchas = base;
        for (CalibrationSnapshot.Point punto : base.plantilla().parametros().get(0).pruebas().get(1).puntos()) {
            List<PointReading> delPatron = new ArrayList<>();
            List<PointReading> delEquipo = new ArrayList<>();
            for (int i = 1; i <= 10; i++) {
                delPatron.add(new PointReading(i, new BigDecimal(patron)));
                delEquipo.add(new PointReading(i, new BigDecimal(equipo)));
            }
            anchas = anchas.conTomas(punto.id(), delPatron, delEquipo);
        }

        return anchas;
    }

    @Test
    @DisplayName("el termohigrómetro de la maqueta: las tomas en 360, los resultados al lado y la gráfica de 340 × 200"
            + " debajo, sin montarse")
    void laMaqueta() {
        CalibrationSheet hoja = hoja(UnaCalibracion.termohigrometroPorToma());
        List<Medida> medidas = medir(hoja);

        assertThat(medidas).as("un bloque de tomas por parámetro").hasSize(2);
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
    @DisplayName("con «−10,25» y con «1013,25» en cada toma nada se monta, y la estimación no se queda corta")
    void lecturasAnchas() {
        for (String[] lecturas : List.of(new String[] {"-10.25", "-10.20"}, new String[] {"1013.25", "1013.30"})) {
            CalibrationSheet hoja = hoja(conLecturas(lecturas[0], lecturas[1]));
            assertThat(repetibilidad(hoja).tomas()).as("%s en tomas", lecturas[0]).isNotNull();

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

    @Test
    @DisplayName("diez tomas, cinco puntos de exactitud y tres de repetibilidad: una hoja por parámetro, sin partir nada")
    void unaHojaPorParametro() {
        byte[] pdf = adaptador.render(hoja(UnaCalibracion.termohigrometroPorToma()));
        List<String> paginas = paginas(pdf);

        assertThat(paginas).hasSize(4);
        assertThat(donde(paginas, "1 · Temperatura")).containsExactly(2);
        assertThat(donde(paginas, "2 · Humedad relativa")).containsExactly(3);
        assertThat(donde(paginas, "Media del patrón")).containsExactly(2, 3);
        assertThat(donde(paginas, "3 de 3 conformes")).containsExactly(2, 3);
        assertThat(donde(paginas, "(continuación)")).isEmpty();
        // Alturas normales: el parámetro acaba bastante antes del pie.
        assertThat(fondoDelTexto(pdf, 2)).isLessThanOrEqualTo(900);
        assertThat(fondoDelTexto(pdf, 3)).isLessThanOrEqualTo(900);
        ClosingAtBottom.Posicion cierre = ClosingAtBottom.posicion(pdf, CalibrationHtmlRenderer.CIERRE).orElseThrow();
        assertThat(cierre.pagina()).isEqualTo(4);
        assertThat(cierre.base()).isCloseTo(CalibrationHtmlRenderer.CIERRE.baseObjetivo(), within(2.0));
    }

    @Test
    @DisplayName("una tabla de tomas que no cabe ni en una hoja vacía se parte entre tomas: la cabecera en cada trozo,"
            + " «(continuación)» en los que siguen, y los resultados, la nota y la gráfica solo en el último")
    void tomasPartidas() {
        // Ochenta tomas: más de las que admite una calibración, forzadas para que la tabla no quepa.
        UnaCalibracion base = UnaCalibracion.termohigrometroPorToma().conPlantilla(p -> UnaCalibracion.cambiarPruebas(
                p, CalibrationSnapshot.Test.REPETIBILIDAD, t -> new CalibrationSnapshot.Test(t.id(), t.forma(), 80,
                        t.carga(), t.puntos())));
        UnaCalibracion larga = base;
        for (CalibrationSnapshot.Point punto : base.plantilla().parametros().get(0).pruebas().get(1).puntos()) {
            List<PointReading> patron = new ArrayList<>();
            List<PointReading> equipo = new ArrayList<>();
            for (int i = 1; i <= 80; i++) {
                patron.add(new PointReading(i, new BigDecimal("19.4")));
                equipo.add(new PointReading(i, new BigDecimal("20.5")));
            }
            larga = larga.conTomas(punto.id(), patron, equipo);
        }
        assertThat(repetibilidad(hoja(larga)).tomas()).isNotNull();

        List<String> paginas = paginas(adaptador.render(hoja(larga)));

        // Las de la temperatura: la humedad, que también pide ochenta, empieza en su propia hoja.
        int humedad = donde(paginas, "2 · Humedad relativa").get(0);
        List<Integer> conTomas = donde(paginas, "LecturaX1X2X3").stream().filter(p -> p < humedad).toList();
        assertThat(conTomas).as("se partió").hasSizeGreaterThan(1);
        int ultima = conTomas.get(conTomas.size() - 1);
        for (int pagina : conTomas.subList(1, conTomas.size())) {
            assertThat(paginas.get(pagina - 1)).as("la hoja %d", pagina)
                    .containsIgnoringCase("Temperatura·Repetibilidad(continuación)");
        }
        for (int pagina : conTomas.subList(0, conTomas.size() - 1)) {
            assertThat(paginas.get(pagina - 1)).as("la hoja %d", pagina).doesNotContain("Mediadelpatrón")
                    .doesNotContain("3de3conformes");
        }
        assertThat(donde(paginas, "Media del patrón").stream().filter(p -> p < humedad).toList())
                .containsExactly(ultima);
        assertThat(paginas.get(ultima - 1)).contains("3de3conformes");
    }
}

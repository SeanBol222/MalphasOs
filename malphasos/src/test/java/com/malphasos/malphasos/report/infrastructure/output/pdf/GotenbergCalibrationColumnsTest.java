package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Columnas;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationChart;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationColumnsFit;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergDelCompose;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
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
 * Los anchos de la repetibilidad en columnas de una balanza, medidos en el Chromium de Gotenberg (revisión del lote B,
 * 2026-12-15): la báscula de la maqueta queda en 210, 270 y 200; con muchos decimales o cargas grandes la tabla de
 * lecturas crece con su contenido y nada se monta; si ni así cabe, la gráfica cede su ancho; y lo que el servidor
 * estima para decidir entre columnas y renglones nunca se queda corto frente a lo que Chromium dibuja.
 *
 * <p>Se mide con un guion que se añade al HTML del informe y escribe las medidas en el propio PDF.
 */
@Testcontainers
class GotenbergCalibrationColumnsTest {

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

    private static CalibrationHtmlRenderer renderer;
    private static GotenbergPdfConverter conversor;

    /** Por cada bloque de columnas: el reparto de la rejilla, y cada tabla con su ancho, lo que pide y su sitio. */
    private static final String GUION = "<pre id='medidas' style='font-size:8px;white-space:pre-wrap'></pre><script>"
            + "window.addEventListener('load',function(){var out=[];"
            + "var r=function(e){return e.getBoundingClientRect();};"
            + "var pide=function(e){var k=e.cloneNode(true);k.style.width='max-content';k.style.position='absolute';"
            + "e.parentNode.appendChild(k);var v=r(k).width;k.remove();return v;};"
            + "document.querySelectorAll('[data-columnas]').forEach(function(g){"
            + "var l=g.querySelector('[data-lecturas-columnas]'),s=g.querySelector('[data-resultados]'),"
            + "c=s.parentNode,f=g.querySelector('figure svg');"
            + "out.push('MEDIDA rejilla='+getComputedStyle(g).gridTemplateColumns.replace(/ /g,'|')"
            + "+' lecturas='+r(l).width+' lecturasPide='+pide(l)+' lecturasDer='+r(l).right"
            + "+' resultados='+r(s).width+' resultadosPide='+pide(s)+' resultadosIzq='+r(c).left+' resultadosDer='+r(c).right"
            + "+' grafica='+(f?r(f).width:0)+' graficaIzq='+(f?r(f).left:99999)+' bloqueDer='+r(g).right);});"
            + "document.getElementById('medidas').textContent=out.join(' ');});</script></body>";

    private static final Pattern MEDIDA = Pattern.compile("MEDIDA rejilla=(\\S+) lecturas=(\\S+) lecturasPide=(\\S+)"
            + " lecturasDer=(\\S+) resultados=(\\S+) resultadosPide=(\\S+) resultadosIzq=(\\S+) resultadosDer=(\\S+)"
            + " grafica=(\\S+) graficaIzq=(\\S+) bloqueDer=(\\S+)");

    /** Lo medido en un bloque de columnas. */
    record Medida(String rejilla, double lecturas, double lecturasPide, double lecturasDer, double resultados,
            double resultadosPide, double resultadosIzq, double resultadosDer, double grafica, double graficaIzq,
            double bloqueDer) {

        /** Nada se sale de su sitio ni se monta sobre lo de al lado. */
        /** El ancho de una columna de la rejilla, desde 0. */
        double columna(int indice) {
            return Double.parseDouble(rejilla.split("\\|")[indice].replace("px", ""));
        }

        void sinMontarse() {
            assertThat(lecturasPide).as("las lecturas caben en su columna").isLessThanOrEqualTo(columna(0) + 0.5);
            assertThat(resultadosPide).as("los resultados caben en la suya").isLessThanOrEqualTo(columna(1) + 0.5);
            assertThat(lecturasPide).as("las lecturas caben en su columna").isLessThanOrEqualTo(lecturas + 0.5);
            assertThat(resultadosPide).as("los resultados caben en la suya").isLessThanOrEqualTo(resultados + 0.5);
            assertThat(lecturasDer).as("las lecturas no llegan a los resultados").isLessThanOrEqualTo(resultadosIzq);
            assertThat(resultadosDer).as("los resultados no llegan a la gráfica").isLessThanOrEqualTo(graficaIzq);
            assertThat(graficaIzq + grafica).as("la gráfica no se sale de la hoja").isLessThanOrEqualTo(bloqueDer + 0.5);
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
    }

    private static CalibrationSheet hoja(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());
    }

    private static Prueba repetibilidad(CalibrationSheet hoja) {
        return hoja.parametros().get(0).pruebas().stream().filter(Prueba::repetibilidad).findFirst().orElseThrow();
    }

    /** Lo medido en cada bloque de columnas del informe, en su orden. */
    private static List<Medida> medir(CalibrationSheet hoja) {
        byte[] pdf = conversor.convert(renderer.render(hoja).replace("</body>", GUION));
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            String texto = new PDFTextStripper().getText(documento).replaceAll("\\s+", " ");
            List<Medida> medidas = new ArrayList<>();
            Matcher m = MEDIDA.matcher(texto);
            while (m.find()) {
                medidas.add(new Medida(m.group(1), n(m, 2), n(m, 3), n(m, 4), n(m, 5), n(m, 6), n(m, 7), n(m, 8),
                        n(m, 9), n(m, 10), n(m, 11)));
            }

            return medidas;
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    private static double n(Matcher m, int grupo) {
        return Double.parseDouble(m.group(grupo));
    }

    private static Medida medirUna(CalibrationSheet hoja) {
        List<Medida> medidas = medir(hoja);
        assertThat(medidas).as("un bloque de columnas medido").hasSize(1);

        return medidas.get(0);
    }

    /** Lo estimado por el servidor no se queda corto frente a lo que Chromium pide. */
    private static void estimaDeMas(Prueba prueba, Medida medida) {
        // La tabla de lecturas no baja de 210, también al medirla: se compara con lo mismo que decide el servidor.
        assertThat(Math.max(210, CalibrationColumnsFit.lecturas(prueba.columnas())))
                .isGreaterThanOrEqualTo(medida.lecturasPide());
        assertThat(CalibrationColumnsFit.resultados(prueba.columnas())).isGreaterThanOrEqualTo(medida.resultadosPide());
    }

    @Test
    @DisplayName("la báscula de la maqueta queda como se aprobó: 210, 270 y 200")
    void laMaqueta() {
        CalibrationSheet hoja = hoja(UnaCalibracion.bascula());
        Medida medida = medirUna(hoja);

        assertThat(medida.rejilla()).isEqualTo("210px|270px|200px");
        assertThat(medida.grafica()).isEqualTo(200);
        medida.sinMontarse();
        estimaDeMas(repetibilidad(hoja), medida);
    }

    @Test
    @DisplayName("0,0001 g cerca de 200 g: la tabla de lecturas pide más de 210 y crece; nada se monta")
    void cuatroDecimales() {
        CalibrationSheet hoja = hoja(UnaCalibracion.repetibilidadEnGramos("0.0001", "0.0003", "0.001",
                List.of("100", "199.9", "200")));
        assertThat(repetibilidad(hoja).columnas()).isNotNull();
        Medida medida = medirUna(hoja);

        assertThat(medida.lecturasPide()).isGreaterThan(210);
        assertThat(medida.columna(0)).isGreaterThan(210);
        assertThat(medida.grafica()).isEqualTo(200);
        medida.sinMontarse();
        estimaDeMas(repetibilidad(hoja), medida);
    }

    @Test
    @DisplayName("0,01 g hasta 5000 g: cabe en los 210 de la maqueta; nada se monta")
    void cargasGrandes() {
        CalibrationSheet hoja = hoja(UnaCalibracion.repetibilidadEnGramos("0.01", "0.05", "0.5",
                List.of("1000", "2500", "5000")));
        assertThat(repetibilidad(hoja).columnas()).isNotNull();
        Medida medida = medirUna(hoja);

        assertThat(medida.rejilla()).startsWith("210px|");
        assertThat(medida.grafica()).isEqualTo(200);
        medida.sinMontarse();
        estimaDeMas(repetibilidad(hoja), medida);
    }

    @Test
    @DisplayName("si las dos tablas no caben con la gráfica entera, la gráfica cede su ancho y nada se monta")
    void laGraficaCede() {
        // 0,00001 g cerca de 220 g: el servidor lo apila (2026-12-16); aquí se fuerza en columnas para ver la rejilla.
        CalibrationSheet hoja = hoja(UnaCalibracion.repetibilidadEnGramos("0.00001", "0.00003", "0.0001",
                List.of("100", "200", "220")));
        assertThat(repetibilidad(hoja).largos()).isTrue();
        Medida medida = medirUna(enColumnas(hoja));

        assertThat(medida.grafica()).isLessThan(200).isGreaterThan(0);
        medida.sinMontarse();
    }

    @Test
    @DisplayName("lo que no cabe ni cediendo la gráfica ya no sale en renglones sino apilado, con la gráfica de 300"
            + " (2026-12-16): sin la rejilla de las columnas")
    void apilado() {
        CalibrationSheet hoja = hoja(UnaCalibracion.repetibilidadEnGramos("0.000001", "0.000003", "0.00001",
                List.of("500", "800", "1000")));

        assertThat(repetibilidad(hoja).largos()).isTrue();
        assertThat(repetibilidad(hoja).grafica().ancho()).isEqualTo(300);
        assertThat(medir(hoja)).isEmpty();
    }

    /** La misma hoja con su repetibilidad puesta en columnas a la fuerza, con los textos de sus filas. */
    private static CalibrationSheet enColumnas(CalibrationSheet hoja) {
        CalibrationSheet.Parametro parametro = hoja.parametros().get(0);
        List<Prueba> pruebas = parametro.pruebas().stream().map(prueba -> {
            if (!prueba.repetibilidad()) {
                return prueba;
            }
            List<List<String>> porCarga = prueba.filas().stream()
                    .map(fila -> fila.lecturas().stream().flatMap(List::stream).toList()).toList();
            List<Columnas.FilaDeLectura> lecturas = new ArrayList<>();
            for (int i = 0; i < porCarga.get(0).size(); i++) {
                int indice = i;
                lecturas.add(new Columnas.FilaDeLectura(i + 1, porCarga.stream().map(l -> l.get(indice)).toList()));
            }
            Columnas columnas = new Columnas(prueba.filas().stream()
                    .map(f -> new Columnas.Carga(f.punto(), f.referencia(), f.tipoReferencia(), f.media(), f.error(),
                            f.desviacion(), f.incertidumbre(), f.emp(), f.conforme(), f.marcado(), f.fuera()))
                    .toList(), lecturas, null);
            CalibrationSheet.Grafica ancha = prueba.grafica();
            CalibrationSheet.Grafica estrecha = new CalibrationSheet.Grafica(CalibrationSheet.Grafica.ANCHO_ESTRECHO,
                    ancha.trazado(), ancha.izquierda(), ancha.ceroY(), ancha.bandas(), ancha.marcas(), ancha.puntos(), CalibrationChart.LEYENDA_ESTRECHA,
                    ancha.descripcion());

            return new Prueba(prueba.nombre(), prueba.descripcion(), true, prueba.columnaPunto(),
                    prueba.columnaReferencia(), prueba.columnaLecturas(), prueba.columnasLectura(), prueba.filas(),
                    prueba.nota(), estrecha, null, columnas);
        }).toList();

        return new CalibrationSheet(hoja.borrador(), hoja.numero(), hoja.numeroOrden(), hoja.empresa(), hoja.logo(),
                hoja.lineaDelEquipo(), hoja.idReporte(), hoja.estado(), hoja.cliente(), hoja.equipo(), hoja.ingreso(),
                hoja.metodo(), hoja.condiciones(), hoja.trazabilidad(), hoja.notasTrazabilidad(),
                List.of(new CalibrationSheet.Parametro(parametro.numero(), parametro.nombre(), parametro.meta(),
                        parametro.aviso(), pruebas)),
                hoja.resumen(), hoja.incertidumbre(), hoja.conformidad(), hoja.relato(), hoja.observaciones(),
                hoja.aclaracion(), hoja.reproduccion(), hoja.firmas(), hoja.pie(), hoja.hojaDeVida());
    }
}

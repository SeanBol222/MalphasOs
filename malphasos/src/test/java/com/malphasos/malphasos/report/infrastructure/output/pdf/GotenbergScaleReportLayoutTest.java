package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot.Parameter;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot.Point;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot.Test;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergDelCompose;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * El informe de las balanzas (lote B) en el Chromium de Gotenberg, con lo que {@link GotenbergCalibrationColumnsTest}
 * no mira: el plato y su tabla, celda a celda, con los números más largos que dan las resoluciones de una balanza real
 * —0,0001 g cerca de 200 g, y 0,01 g hasta 5000 g— en las tres pruebas a la vez, cerrada y en borrador.
 *
 * <p>Los solapes los mide la propia página, después de que el guion reparta: una línea de JavaScript añadida al HTML
 * compara las cajas de cada rejilla del plato y de las columnas y escribe lo que encuentra en el PDF.
 */
@Testcontainers
class GotenbergScaleReportLayoutTest {

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

    private static CalibrationHtmlRenderer renderer;
    private static GotenbergPdfConverter conversor;

    /**
     * Tras el reparto: en cada rejilla del plato y de las columnas, ningún hijo sale de ella ni pisa al siguiente,
     * ninguna tabla sale del hijo que la lleva y ninguna celda desborda su texto.
     */
    private static final String MEDIR = """
            <script>
            window.addEventListener('load', function () {
              var malos = [];
              var rejillas = document.querySelectorAll('.cg-rep-a, .cg-plato');
              function hijoDe(el, rejilla) { while (el.parentElement !== rejilla) { el = el.parentElement; } return el; }
              for (var r = 0; r < rejillas.length; r++) {
                var rejilla = rejillas[r];
                var caja = rejilla.getBoundingClientRect();
                var hijos = [];
                for (var i = 0; i < rejilla.children.length; i++) {
                  if (rejilla.children[i].getBoundingClientRect().width > 0) { hijos.push(rejilla.children[i]); }
                }
                for (var i = 0; i < hijos.length; i++) {
                  var a = hijos[i].getBoundingClientRect();
                  if (a.right > caja.right + 0.5) { malos.push('r' + r + 'h' + i + 'sale' + Math.round(a.right - caja.right)); }
                  if (i + 1 < hijos.length && a.right > hijos[i + 1].getBoundingClientRect().left + 0.5) {
                    malos.push('r' + r + 'h' + i + 'pisa' + Math.round(a.right - hijos[i + 1].getBoundingClientRect().left));
                  }
                }
                var tablas = rejilla.querySelectorAll('table');
                for (var t = 0; t < tablas.length; t++) {
                  var caja2 = tablas[t].getBoundingClientRect();
                  var suyo = hijoDe(tablas[t], rejilla).getBoundingClientRect();
                  if (caja2.right > suyo.right + 0.5) { malos.push('r' + r + 't' + t + 'ancha' + Math.round(caja2.right - suyo.right)); }
                  var celdas = tablas[t].querySelectorAll('td, th');
                  for (var c = 0; c < celdas.length; c++) {
                    if (celdas[c].scrollWidth > celdas[c].clientWidth + 1) { malos.push('r' + r + 't' + t + 'c' + c + 'desborda'); break; }
                  }
                }
              }
              var p = document.createElement('p');
              p.textContent = 'MEDIDA:' + rejillas.length + ':' + (malos.length ? malos.join(';') : 'ninguno') + ':FIN';
              document.body.insertBefore(p, document.body.firstChild);
            });
            </script>
            """;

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
    }

    private static String html(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return renderer.render(CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion()));
    }

    /** El PDF de la página con la medida dentro. */
    private static byte[] medido(UnaCalibracion calibracion) {
        String html = html(calibracion);
        assertThat(html).contains("</body>");

        return conversor.convert(html.replace("</body>", MEDIR + "</body>"));
    }

    /** Lo que midió la página: cuántas rejillas y qué solapes, o «ninguno». */
    private static String medida(byte[] pdf) {
        Matcher m = Pattern.compile("MEDIDA:(\\d+):(.*?):FIN").matcher(String.join("", paginas(pdf)));
        assertThat(m.find()).as("la página no dejó su medida").isTrue();

        return m.group(1) + ":" + m.group(2);
    }

    /** El texto de cada página, sin espacios. */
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

    /**
     * Una balanza de la familia en gramos con sus tres pruebas: la exactitud con una lectura por nominal, la carga en
     * las cinco posiciones con que nace la prueba, y la repetibilidad de esas cargas con esas lecturas.
     */
    static UnaCalibracion balanza(String resolucion, String uPatron, String emp, List<String> nominales,
            List<String> lecturas, String carga, List<String> enPosiciones, List<String> cargas,
            List<List<String>> repetidas) {
        return balanza(resolucion, uPatron, emp, nominales, lecturas, carga, UnaCalibracion.POSICIONES_INICIALES,
                enPosiciones, cargas, repetidas);
    }

    /** La misma, con otros nombres en las cinco posiciones. */
    static UnaCalibracion balanza(String resolucion, String uPatron, String emp, List<String> nominales,
            List<String> lecturas, String carga, List<String> nombres, List<String> enPosiciones, List<String> cargas,
            List<List<String>> repetidas) {
        UnaCalibracion base = UnaCalibracion.gramos(resolucion, uPatron, emp, carga, nominales, lecturas);
        Parameter masa = base.plantilla().parametros().get(0);
        Test exactitud = masa.pruebas().stream().filter(t -> Test.EXACTITUD.equals(t.forma())).findFirst()
                .orElseThrow();
        Test posiciones = masa.pruebas().stream().filter(t -> Test.POSICIONES.equals(t.forma())).findFirst()
                .orElseThrow();

        List<Point> puntosDePosicion = new ArrayList<>();
        for (int i = 0; i < nombres.size(); i++) {
            puntosDePosicion.add(new Point(UUID.randomUUID(), i + 1, null, nombres.get(i),
                    new BigDecimal(emp), false));
        }
        List<Point> puntosDeCarga = new ArrayList<>();
        for (int i = 0; i < cargas.size(); i++) {
            puntosDeCarga.add(new Point(UUID.randomUUID(), i + 1, new BigDecimal(cargas.get(i)), null,
                    new BigDecimal(emp), false));
        }
        CalibrationSnapshot plantilla = new CalibrationSnapshot(base.plantilla().metodo(), List.of(new Parameter(
                masa.id(), masa.nombre(), masa.idUnidad(), masa.unidad(), masa.resolucionEnCero(), List.of(exactitud,
                        new Test(posiciones.id(), Test.POSICIONES, 1, posiciones.carga(), puntosDePosicion),
                        new Test(UUID.randomUUID(), Test.REPETIBILIDAD, repetidas.get(0).size(), null,
                                puntosDeCarga)))),
                CalibrationSnapshot.ACEPTACION_SIMPLE, CalibrationSnapshot.GUM_1, CalibrationSnapshot.BALANZAS);

        ParameterRecord antes = base.registro().parametros().get(0);
        Set<UUID> exactos = exactitud.puntos().stream().map(Point::id).collect(Collectors.toSet());
        List<PointRecord> puntos = new ArrayList<>(
                antes.puntos().stream().filter(p -> exactos.contains(p.idPunto())).toList());
        for (int i = 0; i < puntosDePosicion.size(); i++) {
            puntos.add(new PointRecord(puntosDePosicion.get(i).id(), null,
                    List.of(new PointReading(1, new BigDecimal(enPosiciones.get(i))))));
        }
        for (int i = 0; i < puntosDeCarga.size(); i++) {
            List<PointReading> suyas = new ArrayList<>();
            for (String valor : repetidas.get(i)) {
                suyas.add(new PointReading(suyas.size() + 1, new BigDecimal(valor)));
            }
            puntos.add(new PointRecord(puntosDeCarga.get(i).id(), null, suyas));
        }
        ParameterRecord registro = new ParameterRecord(antes.idParametro(), antes.idUnidad(), antes.resolucion(),
                antes.patrones(), puntos);

        return base.conPlantilla(x -> plantilla)
                .conRegistro(r -> new CalibrationRecord(r.condiciones(), List.of(registro)));
    }

    /** Diez lecturas alrededor de la carga, de paso en paso: carga − 4·paso … carga + 5·paso. */
    private static List<String> diezAlrededor(String carga, String paso) {
        List<String> lecturas = new ArrayList<>();
        for (int i = -4; i <= 5; i++) {
            lecturas.add(new BigDecimal(carga).add(new BigDecimal(paso).multiply(BigDecimal.valueOf(i)))
                    .toPlainString());
        }

        return lecturas;
    }

    /** Una balanza analítica de 0,0001 g, cerca de su máximo de 200 g. */
    static UnaCalibracion analitica() {
        return balanza("0.0001", "0.00012", "0.001",
                List.of("50.0000", "100.0000", "150.0000", "199.9990", "200.0000"),
                List.of("50.0001", "99.9999", "150.0002", "199.9993", "199.9998"),
                "199.9990", List.of("199.9991", "199.9989", "199.9993", "199.9987", "199.9990"),
                List.of("100.0000", "150.0000", "199.9990"),
                List.of(diezAlrededor("100.0000", "0.0001"), diezAlrededor("150.0000", "0.0001"),
                        diezAlrededor("199.9990", "0.0001")));
    }

    /** Una báscula de 0,01 g hasta 5000 g. */
    static UnaCalibracion deCincoKilos() {
        return balanza("0.01", "0.025", "0.1",
                List.of("1000.00", "2000.00", "3000.00", "4000.00", "5000.00"),
                List.of("1000.01", "1999.99", "3000.02", "3999.98", "4999.97"),
                "5000.00", List.of("5000.01", "4999.99", "5000.03", "4999.97", "5000.00"),
                List.of("1000.00", "2500.00", "5000.00"),
                List.of(diezAlrededor("1000.00", "0.01"), diezAlrededor("2500.00", "0.01"),
                        diezAlrededor("5000.00", "0.01")));
    }

    @org.junit.jupiter.api.Test
    @DisplayName("0,0001 g cerca de 200 g: el plato y las columnas sin que una tabla se monte en otra ni una celda"
            + " desborde, cerrado y en borrador")
    void analiticaSinSolapes() {
        assertThat(medida(medido(analitica()))).isEqualTo("2:ninguno");
        assertThat(medida(medido(analitica().borrador()))).isEqualTo("2:ninguno");
    }

    @org.junit.jupiter.api.Test
    @DisplayName("0,01 g hasta 5000 g: el plato y las columnas sin que una tabla se monte en otra ni una celda"
            + " desborde, cerrado y en borrador")
    void deCincoKilosSinSolapes() {
        assertThat(medida(medido(deCincoKilos()))).isEqualTo("2:ninguno");
        assertThat(medida(medido(deCincoKilos().borrador()))).isEqualTo("2:ninguno");
    }

    @org.junit.jupiter.api.Test
    @DisplayName("posiciones con nombres de 60 caracteres, lo más largo que admite el catálogo, y 0,0001 g: el plato se"
            + " dibuja y su tabla no se monta ni se sale de la hoja")
    void nombresLargos() {
        List<String> nombres = List.of(
                "Centro del plato, justo encima del apoyo de la celda de peso",
                "Adelante, izquierda, a un tercio del borde frontal del plato",
                "Atrás, izquierda, a un tercio del borde posterior del plato.",
                "Atrás, derecha, a un tercio del borde posterior del platillo",
                "Adelante, derecha, a un tercio del borde frontal del platito");
        assertThat(nombres).allSatisfy(nombre -> assertThat(nombre.length()).isLessThanOrEqualTo(60));
        UnaCalibracion calibracion = balanza("0.0001", "0.00012", "0.001",
                List.of("50.0000", "100.0000", "150.0000", "199.9990", "200.0000"),
                List.of("50.0001", "99.9999", "150.0002", "199.9993", "199.9998"),
                "199.9990", nombres, List.of("199.9991", "199.9989", "199.9993", "199.9987", "199.9990"),
                List.of("100.0000", "150.0000", "199.9990"),
                List.of(diezAlrededor("100.0000", "0.0001"), diezAlrededor("150.0000", "0.0001"),
                        diezAlrededor("199.9990", "0.0001")));

        assertThat(html(calibracion)).contains("data-plato");
        assertThat(medida(medido(calibracion))).isEqualTo("2:ninguno");
    }

    @org.junit.jupiter.api.Test
    @DisplayName("la medida ve un solape: con la rejilla de las columnas o la del plato estrechadas a la fuerza, lo dice")
    void laMedidaVeUnSolape() {
        String html = html(analitica());
        String columnas = "grid-template-columns: max-content minmax(max-content, 1fr) minmax(0, 200px);";
        String plato = "grid-template-columns: 200px minmax(0, 1fr);";
        assertThat(html).contains(columnas, plato);

        assertThat(medida(conversor.convert(html.replace(columnas, "grid-template-columns: 60px 60px 200px;")
                .replace("</body>", MEDIR + "</body>")))).isNotEqualTo("2:ninguno").contains("r1");
        assertThat(medida(conversor.convert(html.replace(plato, "grid-template-columns: 200px 120px;")
                .replace("</body>", MEDIR + "</body>")))).isNotEqualTo("2:ninguno").contains("r0");
    }
}

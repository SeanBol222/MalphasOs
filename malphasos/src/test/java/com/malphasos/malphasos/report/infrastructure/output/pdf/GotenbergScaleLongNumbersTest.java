package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationColumnsFit;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergDelCompose;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import java.io.IOException;
import java.io.UncheckedIOException;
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
 * Las balanzas con números largos (2026-12-16, maqueta {@code Gen-Balanza-2-Largos}) en el Chromium de Gotenberg: con
 * 0,00001 g hasta 220 g, 0,0001 g hasta 3200 g y 0,000001 g hasta 1000 g, cerradas y en borrador, nada se sale de los
 * 720 del cuerpo de la hoja, nada se monta, la letra mide 12 px de verdad —antes Chromium encogía la hoja entera o le
 * cortaba U, EMP y Conforme— y todos los textos están. Y la estimación del servidor no se queda corta frente a lo que
 * Chromium pide, también en lo que cabe por poco.
 *
 * <p>Las medidas las toma la propia página, después de que el guion reparta: una línea de JavaScript añadida al HTML
 * escribe lo que encuentra en el PDF.
 */
@Testcontainers
class GotenbergScaleLongNumbersTest {

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

    private static CalibrationHtmlRenderer renderer;
    private static GotenbergPdfConverter conversor;
    private static GotenbergReportPdfAdapter adaptador;

    /** El borde derecho del cuerpo de la hoja: la carta de 816 menos 48. */
    private static final double DERECHA = 816 - 48;

    /**
     * Tras el reparto: nada de una prueba pasa del borde derecho del cuerpo; en cada rejilla ningún hijo pisa al
     * siguiente ni sale de ella; ninguna tabla sale del hijo que la lleva; ninguna celda desborda su texto.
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
              var rejillas = document.querySelectorAll('.cg-lado, .cg-plato, .cg-apilada__lado, .cg-rep-a');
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
              // Separadas por espacios y solo las primeras: una línea sin cortes se saldría de la hoja.
              p.textContent = 'SOLAPES:' + rejillas.length + ':' + (malos.length ? malos.slice(0, 12).join(' ') : 'ninguno')
                + ':FIN';
              document.body.insertBefore(p, document.body.firstChild);
            });
            </script>
            """.formatted(DERECHA);

    /** Lo que pide cada tabla de la exactitud o de las posiciones, al mínimo, antes de que nada la estreche. */
    private static final String PIDEN = """
            <script>
            window.addEventListener('load', function () {
              var out = [];
              document.querySelectorAll('[data-prueba] section').forEach(function (s) {
                var t = s.querySelector('.cg-lado > .cg-sec > table, .cg-plato table');
                if (!t || s.closest('[data-continua]')) { return; }
                var k = t.cloneNode(true); k.style.width = 'min-content'; k.style.position = 'absolute';
                t.parentNode.appendChild(k);
                out.push(s.querySelector('.cg-cabeza h2').textContent.trim() + '=' + k.getBoundingClientRect().width
                  + '/' + t.parentNode.getBoundingClientRect().width);
                k.remove();
              });
              var p = document.createElement('p');
              p.textContent = 'PIDEN:' + out.join(';') + ':FIN';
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

    /** Lo que la página escribió entre {@code marca:} y {@code :FIN}. */
    private static String medido(CalibrationSheet hoja, String guion, String marca) {
        byte[] pdf = conversor.convert(renderer.render(hoja).replace("</body>", guion + "</body>"));
        Matcher m = Pattern.compile(marca + ":(.*?):FIN").matcher(String.join("", paginas(pdf)));
        assertThat(m.find()).as("la página no dejó su medida").isTrue();

        return m.group(1);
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

    /** Donde empieza el pie, en puntos desde arriba: la carta mide 792 y el margen del pie, 30 px. */
    private static final double INICIO_DEL_PIE = 11 * 72 - 30 * 0.75;

    /**
     * El ancho más pequeño, en píxeles CSS, de una cifra de las páginas de los parámetros —de la segunda a la
     * penúltima—, sin el pie. Las cifras de Archivo con {@code tabular-nums} son todas iguales, 6,82 a 12 px (medido en
     * Gotenberg); si Chromium encoge la hoja, miden menos. El tamaño de la fuente que da el PDF no sirve: Chromium la
     * escala con la matriz del texto.
     */
    private static double cifraMasPequena(byte[] pdf) {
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
            texto.setStartPage(2);
            texto.setEndPage(documento.getNumberOfPages() - 1);
            texto.getText(documento);

            return menor[0];
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    /** Cada texto de cada prueba —puntos, lecturas y resultados— está en el PDF, sin recortar. */
    private static void todosLosTextos(CalibrationSheet hoja, List<String> paginas) {
        String todo = String.join("", paginas);
        for (Prueba prueba : hoja.parametros().get(0).pruebas()) {
            for (CalibrationSheet.Fila fila : prueba.filas()) {
                List<String> textos = prueba.repetibilidad()
                        ? List.of(fila.referencia(), fila.media(), fila.error(), fila.desviacion(), fila.incertidumbre(),
                                fila.emp(), fila.conforme())
                        : List.of(fila.referencia(), fila.lectura(), fila.error(), fila.incertidumbre(), fila.emp(),
                                fila.conforme());
                for (String texto : textos) {
                    assertThat(todo).as("%s: %s", prueba.nombre(), texto).contains(texto.replaceAll("\\s+", ""));
                }
            }
            if (prueba.columnas() != null) {
                prueba.columnas().lecturas().forEach(l -> l.valores().forEach(v -> assertThat(todo).contains(v)));
            }
        }
    }

    private static List<UnaCalibracion> lasTres() {
        return List.of(UnaCalibracion.cincoDecimales(), UnaCalibracion.cuatroDecimalesHasta3200(),
                UnaCalibracion.seisDecimales());
    }

    @Test
    @DisplayName("los tres casos, cerrados y en borrador: nada pasa de los 720, nada se monta, la letra de las cifras mide"
            + " 12 px y todos los textos están")
    void losTresCasos() {
        for (UnaCalibracion caso : lasTres()) {
            for (UnaCalibracion calibracion : List.of(caso, caso.borrador())) {
                CalibrationSheet hoja = hoja(calibracion);
                assertThat(hoja.parametros().get(0).pruebas()).anySatisfy(p -> assertThat(p.largos()).isTrue());

                assertThat(medido(hoja, SOLAPES, "SOLAPES")).endsWith(":ninguno");
                byte[] pdf = adaptador.render(hoja);
                assertThat(cifraMasPequena(pdf)).as("el ancho de una cifra, en px").isCloseTo(6.82,
                        org.assertj.core.api.Assertions.within(0.05));
                todosLosTextos(hoja, paginas(pdf));
            }
        }
    }

    @Test
    @DisplayName("las medidas ven lo de antes: con la repetibilidad en renglones las cifras miden menos y la tabla pasa"
            + " de los 720; y sin la clase de los números largos, la tabla de la exactitud se sale hacia su gráfica")
    void lasMedidasVenLoDeAntes() {
        // Sin familia, la de cinco decimales sale en renglones, que es como salía con familia antes del lote.
        CalibrationSheet antes = hoja(
                UnaCalibracion.cincoDecimales().conPlantilla(p -> UnaCalibracion.enFamilia(p, null)));
        assertThat(cifraMasPequena(adaptador.render(antes))).isLessThan(6.5);
        assertThat(medido(antes, SOLAPES, "SOLAPES")).contains("fuera");

        String html = renderer.render(hoja(UnaCalibracion.cincoDecimales()));
        assertThat(html).contains("class=\"cg-lado cg-lado--largos\"");
        String sinLargos = html.replace("class=\"cg-lado cg-lado--largos\"", "class=\"cg-lado\"");
        Matcher m = Pattern.compile("SOLAPES:(.*?):FIN").matcher(String.join("",
                paginas(conversor.convert(sinLargos.replace("</body>", SOLAPES + "</body>")))));
        assertThat(m.find()).isTrue();
        // La tabla se sale de su columna, encima de la gráfica.
        assertThat(m.group(1)).contains("ancha");
    }

    /** Lo que Chromium pidió para cada tabla de la exactitud o de las posiciones, y lo que tenía. */
    private record Pide(String prueba, double pide, double tiene) {
    }

    private static List<Pide> piden(CalibrationSheet hoja) {
        List<Pide> piden = new ArrayList<>();
        for (String una : medido(hoja, PIDEN, "PIDEN").split(";")) {
            String[] partes = una.split("[=/]");
            piden.add(new Pide(partes[0], Double.parseDouble(partes[1]), Double.parseDouble(partes[2])));
        }

        return piden;
    }

    @Test
    @DisplayName("lo que el servidor estima para la exactitud y las posiciones nunca se queda corto frente a lo que"
            + " Chromium pide, también con la analítica de 0,0001 g que cabe por poco; y lo que pide cabe donde va")
    void estimaDeMas() {
        List<UnaCalibracion> casos = new ArrayList<>(lasTres());
        casos.addAll(List.of(UnaCalibracion.bascula(), UnaCalibracion.analitica(), UnaCalibracion.deCincoKilos(),
                UnaCalibracion.seisDecimales(NOMBRES_LARGOS)));
        for (UnaCalibracion calibracion : casos) {
            CalibrationSheet hoja = hoja(calibracion);
            for (Pide pide : piden(hoja)) {
                Prueba prueba = hoja.parametros().get(0).pruebas().stream()
                        .filter(p -> p.nombre().equals(pide.prueba())).findFirst().orElseThrow();
                double estimado = (prueba.plato() != null ? 34 : 0)
                        + CalibrationColumnsFit.tabla(prueba.filas(), prueba.columnaPunto(), prueba.columnaReferencia());
                // Con números largos el relleno es menor y Chromium pide menos: se compara contra lo de siempre.
                assertThat(estimado).as("%s estimada", pide.prueba()).isGreaterThanOrEqualTo(pide.pide());
                assertThat(pide.pide()).as("%s cabe en su sitio", pide.prueba()).isLessThanOrEqualTo(pide.tiene() + 0.5);
            }
        }
    }

    /** Nombres de posición de 60 caracteres, lo más largo que admite el catálogo, que se dejan situar. */
    private static final List<String> NOMBRES_LARGOS = List.of(
            "Centro del plato, justo encima del apoyo de la celda de peso",
            "Adelante, izquierda, a un tercio del borde frontal del plato",
            "Atrás, izquierda, a un tercio del borde posterior del plato.",
            "Atrás, derecha, a un tercio del borde posterior del platillo",
            "Adelante, derecha, a un tercio del borde frontal del platito");

    @Test
    @DisplayName("posiciones con nombres de 60 caracteres y seis decimales: el plato se dibuja, la tabla va con menos"
            + " relleno y nada se monta ni se sale")
    void nombresLargosConSeisDecimales() {
        assertThat(NOMBRES_LARGOS).allSatisfy(nombre -> assertThat(nombre.length()).isLessThanOrEqualTo(60));
        CalibrationSheet hoja = hoja(UnaCalibracion.seisDecimales(NOMBRES_LARGOS));
        Prueba posiciones = hoja.parametros().get(0).pruebas().get(1);
        assertThat(posiciones.plato()).isNotNull();
        assertThat(posiciones.largos()).isTrue();

        assertThat(medido(hoja, SOLAPES, "SOLAPES")).endsWith(":ninguno");
        todosLosTextos(hoja, paginas(adaptador.render(hoja)));
    }

    @Test
    @DisplayName("una repetibilidad apilada que no cabe en una hoja vacía se parte entre lecturas: «(continuación)» en el"
            + " trozo que sigue, y la gráfica, la nota y los resultados solo en el último")
    void apiladaPartida() {
        List<String> cargas = List.of("100.00000", "200.00000", "220.00000");
        UnaCalibracion larga = UnaCalibracion.balanzaEnGramos("0.00001", "0.000015", "0.0001",
                List.of("20.00000", "50.00000", "100.00000", "200.00000", "220.00000"),
                List.of("20.00001", "49.99999", "100.00002", "199.99998", "220.00003"),
                "100.00000", UnaCalibracion.POSICIONES_INICIALES,
                List.of("100.00001", "99.99999", "100.00003", "99.99997", "100.00000"), cargas,
                cargas.stream().map(c -> UnaCalibracion.alrededor(c, "0.00001", 60)).toList());
        CalibrationSheet hoja = hoja(larga);
        Prueba repetibilidad = hoja.parametros().get(0).pruebas().get(2);
        assertThat(repetibilidad.largos()).isTrue();
        assertThat(repetibilidad.columnas().lecturas()).hasSize(60);

        List<String> paginas = paginas(adaptador.render(hoja));

        List<Integer> continua = donde(paginas, "Masa · Repetibilidad (continuación)");
        assertThat(continua).isNotEmpty();
        int ultima = continua.get(continua.size() - 1);
        // La primera lectura, en el primer trozo; la última, en el último, con los resultados.
        assertThat(donde(paginas, "99,99996")).first().isEqualTo(continua.get(0) - 1);
        assertThat(donde(paginas, repetibilidad.columnas().lecturas().get(59).valores().get(2))).containsExactly(ultima);
        for (CalibrationSheet.Columnas.Carga carga : repetibilidad.columnas().cargas()) {
            assertThat(donde(paginas, carga.media())).as("la media de %s", carga.etiqueta()).containsExactly(ultima);
        }
        assertThat(donde(paginas, "E ± U de cada punto · banda gris: ±EMP del punto")).containsExactly(ultima);
        assertThat(donde(paginas, repetibilidad.nota().texto())).containsExactly(ultima);
    }
    // ------------------------------------------------------------------------------------------- QA, 2026-12-16

    /**
     * Si ninguna prueba lleva la repetibilidad en columnas junto a su gráfica estrecha, que cede su ancho —y con él la
     * letra de su eje— cuando las dos tablas lo piden (lote B, como antes de este lote). Con ella, que nada se salga
     * lo dicen los solapes: la cifra más pequeña sería la del eje.
     */
    private static boolean sinGraficaQueCede(CalibrationSheet hoja) {
        return hoja.parametros().get(0).pruebas().stream().noneMatch(p -> p.columnas() != null && !p.largos());
    }

    /** Un punto de exactitud, de posición o de repetibilidad con su EMP calculado por interpolación: «±0,001 †». */
    private static UnaCalibracion conDaga(UnaCalibracion calibracion) {
        return calibracion.conPlantilla(plantilla -> {
            CalibrationSnapshot conDaga = plantilla;
            for (String forma : List.of(CalibrationSnapshot.Test.EXACTITUD, CalibrationSnapshot.Test.POSICIONES,
                    CalibrationSnapshot.Test.REPETIBILIDAD)) {
                conDaga = UnaCalibracion.cambiarPruebas(conDaga, forma, prueba -> new CalibrationSnapshot.Test(
                        prueba.id(), prueba.forma(), prueba.repeticiones(), prueba.carga(), prueba.puntos().stream()
                                .map(p -> new CalibrationSnapshot.Point(p.id(), p.orden(), p.valor(), p.posicion(),
                                        p.emp(), true))
                                .toList()));
            }
            return conDaga;
        });
    }

    /** Una balanza con esa exactitud y lo demás corto: la carga en las cinco posiciones y una carga repetida. */
    private static UnaCalibracion exactitudLarga(String resolucion, String uPatron, String emp, List<String> nominales,
            List<String> lecturas) {
        String carga = nominales.get(2);
        return UnaCalibracion.balanzaEnGramos(resolucion, uPatron, emp, nominales, lecturas, carga,
                UnaCalibracion.POSICIONES_INICIALES, List.of(carga, carga, carga, carga, carga), List.of(carga),
                List.of(UnaCalibracion.alrededor(carga, resolucion, 5)));
    }

    /**
     * Las fronteras de la estimación, en lo que pide Chromium: números negativos, un «No», un «*», la «†» del EMP
     * interpolado, cuatro cifras enteras con cuatro decimales —la exactitud que más se acerca a los 400 sin pasarlos—,
     * un cero con lecturas por debajo, termometría bajo cero y un borrador sin lecturas. En cada tabla de exactitud o de
     * posiciones el servidor estima al menos lo que Chromium pide, de modo que nunca dice que cabe lo que no cabe; y la
     * hoja entera no se sale ni se monta, con la letra a 12 px.
     */
    private static List<UnaCalibracion> fronteras() {
        List<String> casiMil = List.of("100.0000", "250.0000", "500.0000", "750.0000", "999.9999");
        UnaCalibracion negativos = exactitudLarga("0.0001", "0.00012", "0.001", casiMil,
                List.of("99.9997", "249.9996", "499.9995", "749.9994", "999.9990"));
        // El cuarto, fuera del EMP; el quinto, dentro pero con su U por encima: «No» y «Sí *».
        UnaCalibracion noYAsterisco = exactitudLarga("0.0001", "0.00012", "0.001", casiMil,
                List.of("99.9997", "249.9996", "499.9995", "749.9980", "999.9991"));
        UnaCalibracion cero = exactitudLarga("0.00001", "0.000015", "0.0001",
                List.of("0.00000", "20.00000", "50.00000", "100.00000", "200.00000"),
                List.of("-0.00002", "19.99998", "49.99997", "99.99996", "199.99995"));
        UnaCalibracion bajoCero = exactitudLarga("0.001", "0.0015", "0.01",
                List.of("-40.000", "-20.000", "0.000", "20.000", "40.000"),
                List.of("-40.003", "-20.002", "-0.001", "19.998", "39.997"))
                .conPlantilla(p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.TERMOMETRIA));
        // Sin la exactitud: con diez puntos sin resultado, «3 de 3 · 10 sin resultado» se sale de la franja de la
        // portada y Chromium encoge todo el informe, ya en main y en cualquier balanza (hallazgo de QA, aparte).
        UnaCalibracion vacio = UnaCalibracion.seisDecimales().borrador();
        for (int i = 0; i < 5; i++) {
            vacio = vacio.conLecturas(vacio.idPunto(CalibrationSnapshot.Test.EXACTITUD, i));
        }

        return List.of(negativos, noYAsterisco, conDaga(noYAsterisco), cero, conDaga(cero), bajoCero, vacio,
                conDaga(UnaCalibracion.analitica()), conDaga(UnaCalibracion.seisDecimales()));
    }

    @Test
    @DisplayName("QA: en las fronteras —negativos, «No», «*», «†», casi mil gramos, termometría bajo cero, un borrador"
            + " vacío— la estimación nunca se queda corta y nada se sale, se monta ni se encoge")
    void fronterasDeLaEstimacion() {
        for (UnaCalibracion calibracion : fronteras()) {
            CalibrationSheet hoja = hoja(calibracion);
            for (Pide pide : piden(hoja)) {
                Prueba prueba = hoja.parametros().get(0).pruebas().stream()
                        .filter(p -> p.nombre().equals(pide.prueba())).findFirst().orElseThrow();
                double estimado = (prueba.plato() != null ? 34 : 0)
                        + CalibrationColumnsFit.tabla(prueba.filas(), prueba.columnaPunto(), prueba.columnaReferencia());
                assertThat(estimado).as("%s estimada", pide.prueba()).isGreaterThanOrEqualTo(pide.pide());
                // Lo que el servidor dio por bueno cabe de verdad en los 400 o los 500 de siempre.
                if (!prueba.largos()) {
                    assertThat(pide.pide()).as("%s cabe en su sitio", pide.prueba())
                            .isLessThanOrEqualTo(pide.tiene() + 0.5);
                }
            }
            assertThat(medido(hoja, SOLAPES, "SOLAPES")).endsWith(":ninguno");
            byte[] pdf = adaptador.render(hoja);
            if (sinGraficaQueCede(hoja)) {
                assertThat(cifraMasPequena(pdf)).as("el ancho de una cifra, en px").isCloseTo(6.82,
                        org.assertj.core.api.Assertions.within(0.05));
            }
            todosLosTextos(hoja, paginas(pdf));
        }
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
    @DisplayName("QA: una, dos y tres cargas de seis decimales, con cinco y con diez lecturas, y la apilada con un «No» y"
            + " un «Sí *»: nada se sale, se monta ni se encoge, y todos los textos están")
    void cargasYLecturas() {
        List<UnaCalibracion> casos = new ArrayList<>();
        for (int lecturas : new int[] {5, 10}) {
            for (int cuantas = 1; cuantas <= 3; cuantas++) {
                casos.add(cargas(cuantas, lecturas));
            }
        }
        UnaCalibracion noYAsterisco = cargas(3, 5);
        String[] lejos = new String[5];
        java.util.Arrays.fill(lejos, "800.000020");
        String[] alBorde = new String[5];
        java.util.Arrays.fill(alBorde, "1000.000009");
        noYAsterisco = noYAsterisco.conLecturas(noYAsterisco.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 1), lejos);
        noYAsterisco = noYAsterisco.conLecturas(noYAsterisco.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 2),
                alBorde);
        casos.add(noYAsterisco);
        casos.add(conDaga(noYAsterisco));

        for (UnaCalibracion calibracion : casos) {
            CalibrationSheet hoja = hoja(calibracion);
            assertThat(medido(hoja, SOLAPES, "SOLAPES")).endsWith(":ninguno");
            byte[] pdf = adaptador.render(hoja);
            if (sinGraficaQueCede(hoja)) {
                assertThat(cifraMasPequena(pdf)).as("el ancho de una cifra, en px").isCloseTo(6.82,
                        org.assertj.core.api.Assertions.within(0.05));
            }
            todosLosTextos(hoja, paginas(pdf));
        }
        Prueba apilada = hoja(noYAsterisco).parametros().get(0).pruebas().get(2);
        assertThat(apilada.largos()).isTrue();
        assertThat(apilada.columnas().cargas()).extracting(CalibrationSheet.Columnas.Carga::conforme)
                .containsExactly("Sí", "No", "Sí");
        assertThat(apilada.columnas().cargas().get(2).marcado()).isTrue();
    }
}

package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.ClosingAtBottom;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergDelCompose;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
 * Cómo se reparte en hojas el informe de calibración con lo que la maqueta no dibujó (2026-12-11), contra un
 * Gotenberg de verdad: un parámetro de un solo punto, tres parámetros, una exactitud de veinte puntos que cabe
 * entera, tablas que no caben en una hoja ni en dos, y textos largos del cliente y de las observaciones. Las reglas
 * son las del informe técnico: una parte que cabe no se parte, cada punto entero en una sola hoja, y las firmas al
 * pie de la última hoja junto al resumen del servicio, nunca solas. Y las de partir una prueba, del 2026-12-11: solo
 * la que no cabe ni en una hoja vacía, con «(continuación)» en cada hoja que sigue y la nota y la gráfica al final.
 * Gotenberg arranca con la orden de producción, leída del compose —ver {@link GotenbergDelCompose}—.
 */
@Testcontainers
class GotenbergCalibrationPaginationTest {

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

    private static GotenbergReportPdfAdapter adaptador;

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
        adaptador = new GotenbergReportPdfAdapter(
                new PrintableReportRenderer(new ReportHtmlRenderer(motor(), "http://localhost:5173",
                        new PoweredByMark("9.8.7")),
                        new CalibrationHtmlRenderer(motor(), "http://localhost:5173", new PoweredByMark("9.8.7"))),
                new GotenbergPdfConverter("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000)));
    }

    private static byte[] pdf(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();
        CalibrationSheet hoja = CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());

        return adaptador.render(hoja);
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

    /** Las páginas, desde 1, que contienen el texto, sin mirar mayúsculas. */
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

    /** Cuántas veces sale el texto en todo el informe. */
    private static int veces(List<String> paginas, String texto) {
        String todo = String.join("", paginas);
        String buscado = texto.replaceAll("\\s+", "");
        int veces = 0;
        for (int desde = todo.indexOf(buscado); desde >= 0; desde = todo.indexOf(buscado, desde + 1)) {
            veces++;
        }

        return veces;
    }

    /** Las firmas al pie de la última página, con el resumen del servicio en la misma: nunca solas. */
    private static void firmasAlPie(byte[] pdf, List<String> paginas) {
        ClosingAtBottom.Posicion cierre = ClosingAtBottom.posicion(pdf, CalibrationHtmlRenderer.CIERRE).orElseThrow();
        assertThat(cierre.pagina()).isEqualTo(paginas.size());
        assertThat(cierre.base()).isCloseTo(CalibrationHtmlRenderer.CIERRE.baseObjetivo(), within(2.0));
        assertThat(donde(paginas, "Resumen del servicio")).containsExactly(paginas.size());
        assertThat(donde(paginas, "Observaciones.")).containsExactly(paginas.size());
    }

    /** La fila de un punto de {@link UnaCalibracion#exactitud}: X1 con nominal 20,0, lectura 20,1 y E +0,10. */
    private static String fila(int indice) {
        return "X" + (indice + 1) + (20 + indice) + ",0" + (20 + indice) + ",1+0,10±0,31±1Sí";
    }

    @Test
    @DisplayName("un parámetro de un solo punto: tres hojas, sin partir nada")
    void unPunto() {
        byte[] pdf = pdf(UnaCalibracion.exactitud(1, 1));
        List<String> paginas = paginas(pdf);

        assertThat(paginas).hasSize(3);
        assertThat(donde(paginas, "1 · Temperatura 1")).containsExactly(2);
        assertThat(donde(paginas, fila(0))).containsExactly(2);
        assertThat(donde(paginas, "1 punto · una lectura por punto")).containsExactly(2);
        assertThat(donde(paginas, "(continuación)")).isEmpty();
        assertThat(donde(paginas, "Resumen y cierre")).containsExactly(3);
        firmasAlPie(pdf, paginas);
    }

    @Test
    @DisplayName("tres parámetros: una hoja cada uno entre la portada y el cierre")
    void tresParametros() {
        byte[] pdf = pdf(UnaCalibracion.exactitud(3, 5));
        List<String> paginas = paginas(pdf);

        assertThat(paginas).hasSize(5);
        assertThat(donde(paginas, "1 · Temperatura 1")).containsExactly(2);
        assertThat(donde(paginas, "2 · Temperatura 2")).containsExactly(3);
        assertThat(donde(paginas, "3 · Temperatura 3")).containsExactly(4);
        assertThat(donde(paginas, "Resumen y cierre")).containsExactly(5);
        // Con más de un parámetro, el resumen lleva su total.
        assertThat(donde(paginas, "Total15de15")).containsExactly(5);
        for (int pagina = 1; pagina <= 5; pagina++) {
            assertThat(paginas.get(pagina - 1)).contains("Página" + pagina + "de5");
        }
        firmasAlPie(pdf, paginas);
    }

    @Test
    @DisplayName("veinte puntos de exactitud caben en la hoja de su parámetro: no se parten")
    void veintePuntos() {
        byte[] pdf = pdf(UnaCalibracion.exactitud(1, 20));
        List<String> paginas = paginas(pdf);

        assertThat(paginas).hasSize(3);
        for (int punto = 0; punto < 20; punto++) {
            assertThat(donde(paginas, fila(punto))).as("el punto X%d", punto + 1).containsExactly(2);
        }
        assertThat(donde(paginas, "(continuación)")).isEmpty();
        firmasAlPie(pdf, paginas);
    }

    /** Las hojas, desde 1, en las que está cada punto: una sola por punto, y en orden. */
    private static List<Integer> hojaDeCadaPunto(List<String> paginas, int puntos,
            java.util.function.IntFunction<String> fila) {
        List<Integer> hojas = new ArrayList<>();
        for (int punto = 0; punto < puntos; punto++) {
            List<Integer> suyas = donde(paginas, fila.apply(punto));
            assertThat(suyas).as("el punto X%d", punto + 1).hasSize(1);
            hojas.add(suyas.get(0));
        }
        assertThat(hojas).isSorted();

        return hojas;
    }

    private static String filaDeRepetibilidad(int indice) {
        return (20 + indice) + ",10+0,10";
    }

    @Test
    @DisplayName("una exactitud que no cabe ni en dos hojas: cada punto una vez y en orden, con la cabecera en cada hoja")
    void exactitudLarga() {
        byte[] pdf = pdf(UnaCalibracion.exactitud(1, 120));
        List<String> paginas = paginas(pdf);

        List<Integer> hojas = hojaDeCadaPunto(paginas, 120, GotenbergCalibrationPaginationTest::fila);
        int ultimaDelParametro = hojas.get(119);
        assertThat(hojas.get(0)).isEqualTo(2);
        assertThat(ultimaDelParametro).isGreaterThan(3);
        // La primera hoja que sigue lo dice; el título va en mayúsculas, como el de cada sección.
        assertThat(paginas.get(2)).containsIgnoringCase("Temperatura1·Exactitud(continuación)");
        for (int pagina = 3; pagina <= ultimaDelParametro; pagina++) {
            assertThat(paginas.get(pagina - 1)).as("la hoja %d", pagina).contains("PuntoNominalLecturaEUEMPConforme");
        }
        assertThat(donde(paginas, "Resumen y cierre")).containsExactly(paginas.size());
        // La nota y la gráfica, solo con el último trozo y después de su última fila.
        assertThat(donde(paginas, "120 de 120 conformes")).containsExactly(ultimaDelParametro);
        assertThat(donde(paginas, "banda gris: ±EMP del punto")).containsExactly(ultimaDelParametro);
        String ultima = paginas.get(ultimaDelParametro - 1);
        assertThat(ultima.indexOf("120de120conformes")).isGreaterThan(ultima.indexOf(fila(119)));
        firmasAlPie(pdf, paginas);
    }

    @Test
    @DisplayName("una prueba que no cabe tras la anterior pero sí en una hoja vacía pasa entera a la siguiente, sin"
            + " partirse")
    void cabeEnUnaHojaVacia() {
        // Diez puntos de treinta lecturas pasan del llenado aun solos en su hoja, pero caben en ella.
        byte[] pdf = pdf(UnaCalibracion.exactitudYRepetibilidad(5, 10, 30));
        List<String> paginas = paginas(pdf);

        assertThat(paginas).hasSize(4);
        assertThat(donde(paginas, "1 · Temperatura")).containsExactly(2);
        assertThat(donde(paginas, "5 puntos · una lectura por punto")).containsExactly(2);
        assertThat(donde(paginas, "Lecturas del equipo, de la 1 a la 30")).containsExactly(3);
        assertThat(hojaDeCadaPunto(paginas, 10, GotenbergCalibrationPaginationTest::filaDeRepetibilidad))
                .containsOnly(3);
        assertThat(donde(paginas, "10 de 10 conformes")).containsExactly(3);
        assertThat(donde(paginas, "(continuación)")).isEmpty();
        assertThat(donde(paginas, "Resumen y cierre")).containsExactly(4);
        firmasAlPie(pdf, paginas);
    }

    @Test
    @DisplayName("treinta puntos de treinta lecturas: cada punto entero en una hoja, en orden, con la cabecera en cada hoja")
    void repetibilidadMaxima() {
        byte[] pdf = pdf(UnaCalibracion.repetibilidad(30, 30));
        List<String> paginas = paginas(pdf);

        List<Integer> hojas = hojaDeCadaPunto(paginas, 30, GotenbergCalibrationPaginationTest::filaDeRepetibilidad);
        int ultimaDelParametro = hojas.get(29);
        assertThat(ultimaDelParametro).isGreaterThan(3);
        assertThat(paginas.get(2)).containsIgnoringCase("Temperatura·Repetibilidad(continuación)");
        for (int pagina = 3; pagina <= ultimaDelParametro; pagina++) {
            assertThat(paginas.get(pagina - 1)).as("la hoja %d", pagina).contains("Lecturasdelequipo,dela1ala30");
        }
        assertThat(donde(paginas, "30 de 30 conformes")).containsExactly(ultimaDelParametro);
        firmasAlPie(pdf, paginas);
    }

    @Test
    @DisplayName("una prueba de más de dos hojas dice «(continuación)» en cada hoja que sigue")
    void continuacionEnCadaHoja() {
        List<String> exactitud = paginas(pdf(UnaCalibracion.exactitud(1, 120)));
        int ultima = hojaDeCadaPunto(exactitud, 120, GotenbergCalibrationPaginationTest::fila).get(119);
        for (int pagina = 3; pagina <= ultima; pagina++) {
            assertThat(exactitud.get(pagina - 1)).as("la hoja %d", pagina)
                    .containsIgnoringCase("Temperatura1·Exactitud(continuación)");
        }

        List<String> repetibilidad = paginas(pdf(UnaCalibracion.repetibilidad(30, 30)));
        ultima = hojaDeCadaPunto(repetibilidad, 30, GotenbergCalibrationPaginationTest::filaDeRepetibilidad).get(29);
        for (int pagina = 3; pagina <= ultima; pagina++) {
            assertThat(repetibilidad.get(pagina - 1)).as("la hoja %d", pagina)
                    .containsIgnoringCase("Temperatura·Repetibilidad(continuación)");
        }
    }

    /** Dónde acaba el texto de una página, en píxeles desde arriba, sin contar el pie: lo que la hoja se llenó. */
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
    @DisplayName("cada trozo de una prueba partida llena su hoja como mucho hasta el 75 % del alto útil, también el"
            + " último, con la nota y la gráfica")
    void cadaTrozoRespetaElLlenado() {
        double limite = 1020 * 0.75;
        byte[] repetibilidad = pdf(UnaCalibracion.repetibilidad(30, 30));
        List<String> paginas = paginas(repetibilidad);
        int ultima = hojaDeCadaPunto(paginas, 30, GotenbergCalibrationPaginationTest::filaDeRepetibilidad).get(29);
        for (int pagina = 2; pagina <= ultima; pagina++) {
            assertThat(fondoDelTexto(repetibilidad, pagina)).as("la hoja %d", pagina).isLessThanOrEqualTo(limite);
        }

        byte[] exactitud = pdf(UnaCalibracion.exactitud(1, 120));
        paginas = paginas(exactitud);
        ultima = hojaDeCadaPunto(paginas, 120, GotenbergCalibrationPaginationTest::fila).get(119);
        for (int pagina = 2; pagina <= ultima; pagina++) {
            assertThat(fondoDelTexto(exactitud, pagina)).as("la hoja %d", pagina).isLessThanOrEqualTo(limite);
        }
    }

    @Test
    @DisplayName("cuando las últimas filas caben pero no con la nota y la gráfica, la última fila pasa con ellas: la nota"
            + " nunca va sola tras la cabecera")
    void laNotaNoVaSola() {
        // Medidos en Gotenberg el 2026-12-11: el último trozo de estas dos cabe sin su nota y su gráfica, no con ellas.
        // Y la penúltima fila se queda en la hoja anterior: si no, la última no habría tenido que pasar con la nota, y
        // la prueba pasaría sin recorrer ese camino.
        List<String> repetibilidad = paginas(pdf(UnaCalibracion.repetibilidad(18, 30)));
        List<Integer> hojas = hojaDeCadaPunto(repetibilidad, 18, GotenbergCalibrationPaginationTest::filaDeRepetibilidad);
        int ultima = hojas.get(17);
        assertThat(hojas.get(16)).as("la hoja de la penúltima fila").isEqualTo(ultima - 1);
        assertThat(donde(repetibilidad, "18 de 18 conformes")).containsExactly(ultima);
        assertThat(donde(repetibilidad, "banda gris: ±EMP del punto")).containsExactly(ultima);

        List<String> exactitud = paginas(pdf(UnaCalibracion.exactitud(1, 48)));
        hojas = hojaDeCadaPunto(exactitud, 48, GotenbergCalibrationPaginationTest::fila);
        ultima = hojas.get(47);
        assertThat(hojas.get(46)).as("la hoja de la penúltima fila").isEqualTo(ultima - 1);
        assertThat(donde(exactitud, "48 de 48 conformes")).containsExactly(ultima);
    }

    @Test
    @DisplayName("la báscula de la maqueta del lote B —cinco puntos, cinco posiciones y tres cargas de diez lecturas—"
            + " ocupa una sola hoja de parámetro, con el plato y la repetibilidad en columnas")
    void basculaEnUnaHoja() {
        byte[] pdf = pdf(UnaCalibracion.bascula());
        List<String> paginas = paginas(pdf);

        assertThat(paginas).hasSize(3);
        assertThat(donde(paginas, "1 · Masa")).containsExactly(2);
        assertThat(donde(paginas, "5 puntos · una lectura por punto")).containsExactly(2);
        assertThat(donde(paginas, "una carga de 60,0 kg en 5 posiciones del plato")).containsExactly(2);
        assertThat(donde(paginas, "El número de cada fila es el del dibujo.")).containsExactly(2);
        assertThat(donde(paginas, "3 puntos · 10 lecturas por punto")).containsExactly(2);
        assertThat(donde(paginas, "3 de 3 conformes")).containsExactly(2);
        // Las dos gráficas en la misma hoja: la de la exactitud y la estrecha de la repetibilidad.
        assertThat(veces(paginas, "banda gris: ±EMP")).isEqualTo(2);
        assertThat(veces(paginas, "banda gris: ±EMP del punto")).isEqualTo(1);
        assertThat(donde(paginas, "(continuación)")).isEmpty();
        assertThat(fondoDelTexto(pdf, 2)).isLessThanOrEqualTo(1020);
        firmasAlPie(pdf, paginas);
    }

    @Test
    @DisplayName("la báscula con treinta lecturas por carga: la repetibilidad no cabe tras las posiciones y pasa entera"
            + " a la hoja siguiente, sin partirse")
    void basculaConTreintaLecturas() {
        byte[] pdf = pdf(UnaCalibracion.bascula(30));
        List<String> paginas = paginas(pdf);

        assertThat(paginas).hasSize(4);
        assertThat(donde(paginas, "1 · Masa")).containsExactly(2);
        assertThat(donde(paginas, "una carga de 60,0 kg en 5 posiciones del plato")).containsExactly(2);
        assertThat(donde(paginas, "3 puntos · 30 lecturas por punto")).containsExactly(3);
        // La fila de la lectura 30, con sus tres cargas, y los resultados con la gráfica, en la misma hoja.
        assertThat(donde(paginas, "3040,080,0120,0")).containsExactly(3);
        assertThat(donde(paginas, "3 de 3 conformes")).containsExactly(3);
        // La gráfica estrecha con ellos; la de la exactitud, con su leyenda entera, se queda en la anterior.
        assertThat(paginas.get(2)).contains("bandagris:±EMP").doesNotContain("±EMPdelpunto");
        assertThat(donde(paginas, "banda gris: ±EMP del punto")).containsExactly(2);
        assertThat(donde(paginas, "(continuación)")).isEmpty();
        assertThat(donde(paginas, "Resumen y cierre")).containsExactly(4);
        firmasAlPie(pdf, paginas);
    }

    /**
     * La hoja, desde 1, de cada fila de lectura de las columnas de {@link UnaCalibracion#bascula(int)}: «7 40,0 80,0
     * 120,0», leída por su posición en la hoja, porque en el orden del texto las columnas se entremezclan.
     */
    private static java.util.Map<Integer, Integer> hojaDeCadaLectura(byte[] pdf) {
        java.util.regex.Pattern fila = java.util.regex.Pattern.compile("(?<![\\d,])(\\d+) 40,0 80,0 120,0");
        java.util.Map<Integer, Integer> hojas = new java.util.TreeMap<>();
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            for (int pagina = 1; pagina <= documento.getNumberOfPages(); pagina++) {
                PDFTextStripper texto = new PDFTextStripper();
                texto.setSortByPosition(true);
                texto.setStartPage(pagina);
                texto.setEndPage(pagina);
                java.util.regex.Matcher m = fila.matcher(texto.getText(documento).replaceAll("\\s+", " "));
                while (m.find()) {
                    Integer antes = hojas.put(Integer.valueOf(m.group(1)), pagina);
                    assertThat(antes).as("la lectura %s sale una sola vez", m.group(1)).isNull();
                }
            }

            return hojas;
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    @Test
    @DisplayName("la repetibilidad en columnas que no cabe ni en una hoja vacía se parte entre lecturas: cada trozo con la"
            + " cabecera, «(continuación)» en los que siguen, y los resultados, la nota y la gráfica solo en el último")
    void columnasPartidas() {
        // Sesenta lecturas por carga: más de las que admite una calibración, forzadas para que la tabla no quepa.
        byte[] pdf = pdf(UnaCalibracion.bascula(60));
        List<String> paginas = paginas(pdf);

        java.util.Map<Integer, Integer> hojas = hojaDeCadaLectura(pdf);
        assertThat(hojas.keySet()).containsExactlyElementsOf(java.util.stream.IntStream.rangeClosed(1, 60).boxed().toList());
        assertThat(List.copyOf(hojas.values())).isSorted();
        int primera = hojas.get(1);
        int ultima = hojas.get(60);
        assertThat(ultima).as("se partió").isGreaterThan(primera);
        assertThat(donde(paginas, "3 puntos · 60 lecturas por punto")).containsExactly(primera);

        // El primer trozo: la cabecera de las lecturas, sin resultados, sin nota y sin la gráfica estrecha. La de la
        // exactitud, con su leyenda entera, puede compartir la hoja.
        String delPrimero = paginas.get(primera - 1);
        assertThat(delPrimero).contains("LecturaX1").doesNotContain("Resultado").doesNotContain("3de3conformes");
        assertThat(veces(List.of(delPrimero), "bandagris:±EMP")).isEqualTo(veces(List.of(delPrimero), "±EMPdelpunto"));

        // Cada trozo que sigue: su título de continuación y la cabecera repetida.
        for (int pagina = primera + 1; pagina <= ultima; pagina++) {
            assertThat(paginas.get(pagina - 1)).as("la hoja %d", pagina)
                    .containsIgnoringCase("Masa·Repetibilidad(continuación)").contains("LecturaX1");
        }
        for (int pagina = primera; pagina < ultima; pagina++) {
            String hoja = paginas.get(pagina - 1);
            assertThat(hoja).as("la hoja %d", pagina).doesNotContain("Resultado").doesNotContain("3de3conformes");
            // Ninguna gráfica estrecha: si hay una leyenda, es la entera de la exactitud.
            assertThat(veces(List.of(hoja), "bandagris:±EMP")).as("la hoja %d", pagina)
                    .isEqualTo(veces(List.of(hoja), "±EMPdelpunto"));
        }

        // El último: los resultados, la nota y la gráfica estrecha, una sola vez en el informe.
        String delUltimo = paginas.get(ultima - 1);
        assertThat(delUltimo).contains("Resultado").contains("Media").contains("3de3conformes")
                .contains("bandagris:±EMP").doesNotContain("±EMPdelpunto");
        assertThat(donde(paginas, "3 de 3 conformes")).containsExactly(ultima);
        assertThat(donde(paginas, "Resumen y cierre")).containsExactly(paginas.size());
        firmasAlPie(pdf, paginas);
    }

    @Test
    @DisplayName("un cliente de nombre largo y las observaciones más largas que admite el API: las firmas no quedan solas")
    void textosLargos() {
        UnaCalibracion calibracion = UnaCalibracion.termohigrometro();
        calibracion.razonSocial = "Fundación Hospitalaria de Ejemplo para la Atención Integral del Paciente Crónico"
                + " y de Alta Complejidad de la Región Central, Sede de Investigación y Docencia Universitaria";
        // Las observaciones, tan largas como las deja escribir el API: 500 caracteres.
        calibracion.observaciones = "Observación de ejemplo con texto corrido para llenar la hoja. ".repeat(8)
                .substring(0, 475) + "Fin de las observaciones.";
        assertThat(calibracion.observaciones).hasSize(500);
        byte[] pdf = pdf(calibracion);
        List<String> paginas = paginas(pdf);

        assertThat(donde(paginas, "Sede de Investigación y Docencia Universitaria")).containsExactly(1);
        assertThat(donde(paginas, "1 · Temperatura")).containsExactly(2);
        assertThat(donde(paginas, "2 · Humedad relativa")).containsExactly(3);
        // Las observaciones, enteras y en la hoja de las firmas: el cierre no se parte ni las deja solas.
        assertThat(donde(paginas, "Fin de las observaciones.")).containsExactly(paginas.size());
        assertThat(veces(paginas, "Fin de las observaciones.")).isEqualTo(1);
        firmasAlPie(pdf, paginas);
    }
}

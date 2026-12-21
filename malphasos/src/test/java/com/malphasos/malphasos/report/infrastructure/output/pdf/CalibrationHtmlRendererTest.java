package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.ReportSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnInforme;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.CajasDelMargen;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PdfMetadata;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * Lo que imprime el informe de calibración (2026-12-11), leído en el HTML que Gotenberg convierte: la maqueta
 * aprobada ese día, pintada con la hoja ya compuesta.
 */
class CalibrationHtmlRendererTest {

    private static final PoweredByMark MARCA = new PoweredByMark("9.8.7");

    private static final CalibrationHtmlRenderer RENDERER =
            new CalibrationHtmlRenderer(motor(), "https://malphasos.example/", MARCA);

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

    private static CalibrationSheet hoja(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());
    }

    private static Document pintar(CalibrationSheet hoja) {
        return Jsoup.parse(RENDERER.render(hoja));
    }

    private static Document pintar(UnaCalibracion calibracion) {
        return pintar(hoja(calibracion));
    }

    private static String texto(Document hoja, String selector) {
        Element elemento = hoja.selectFirst(selector);

        return elemento == null ? null : elemento.text();
    }

    /** Las hojas de estilo leídas, con los escapes de Thymeleaf deshechos: ver {@code ReportHtmlRendererTest}. */
    private static String estilos(Document hoja) {
        String css = hoja.select("style").stream().map(Element::data).collect(Collectors.joining("\n"));

        return Pattern.compile("\\\\(?:([0-9A-Fa-f]{1,6}) ?|(.))").matcher(css).replaceAll(escape -> Matcher
                .quoteReplacement(escape.group(1) != null
                        ? Character.toString(Integer.parseInt(escape.group(1), 16))
                        : escape.group(2)));
    }

    @Test
    @DisplayName("la portada: título con el número, la orden, el equipo, las cuatro cajas y el rango del modelo")
    void portada() {
        Document hoja = pintar(UnaCalibracion.termohigrometro());

        assertThat(texto(hoja, "title")).isEqualTo("Informe de calibración N.º 8C42F1");
        assertThat(texto(hoja, "h1")).isEqualTo("Informe de calibración N.º 8C42F1");
        assertThat(texto(hoja, "[data-numero-orden]")).isEqualTo("Orden N.º 51F0B8");
        assertThat(texto(hoja, "[data-equipo]"))
                .isEqualTo("Termohigrómetro digital · EQ&MD · DIGITAL · Serie ETHMX1162");
        assertThat(texto(hoja, "[data-banda-continua] .rs-banda__numero-rotulo")).isEqualTo("Informe de calibración");
        assertThat(texto(hoja, "[data-resultado]")).isEqualTo("Apto para el servicio");
        assertThat(texto(hoja, "[data-fecha]")).isEqualTo("25 ago 2026");
        assertThat(texto(hoja, "[data-proxima]")).isEqualTo("25 ago 2027");
        // Sin partir «16 de 16» ni «7 con *»: espacios duros, y el corte en el punto.
        assertThat(hoja.selectFirst("[data-conformes]").wholeText()).isEqualTo("16 de 16 · 7 con *");
        assertThat(texto(hoja, "[data-rango]")).isEqualTo("−20 °C a 50 °C · 10 a 100 %HR");
        assertThat(texto(hoja, "[data-metodo]")).startsWith("Método comparativo");
        assertThat(hoja.select("[data-condiciones] b").eachText())
                .containsExactly("19,7 °C → 19,9 °C", "55 %HR → 52 %HR", "No registrada");
        assertThat(hoja.select("[data-qr]")).hasSize(1);
        assertThat(hoja.selectFirst("[data-qr]").attr("aria-label"))
                .isEqualTo("Código QR: https://malphasos.example/reportes/8c42f100-0000-4000-8000-000000000001/documento");
    }

    @Test
    @DisplayName("tres clases de parte, cada una su hoja: la portada, una por parámetro y el cierre")
    void partes() {
        Document hoja = pintar(UnaCalibracion.termohigrometro());

        assertThat(hoja.select(".rs-hoja").eachAttr("data-parte"))
                .containsExactly("portada", "parametro", "parametro", "cierre");
        assertThat(hoja.select("[data-titulo-parametro]").eachText())
                .containsExactly("1 · Temperatura", "2 · Humedad relativa");
        // El título va en el bloque de la primera prueba, y cada prueba es un bloque.
        Element temperatura = hoja.select(".rs-hoja[data-parte=parametro]").get(0);
        assertThat(temperatura.select("[data-bloques] > [data-prueba]")).hasSize(2);
        assertThat(temperatura.select("[data-bloques] > [data-prueba]").get(0).select("[data-titulo-parametro]")).hasSize(1);
        assertThat(temperatura.select("[data-bloques] > [data-prueba]").get(1).select("[data-titulo-parametro]")).isEmpty();
        // Cada tabla de puntos se puede partir entre puntos, con su título de continuación.
        assertThat(temperatura.select("table[data-partible]")).hasSize(2);
        assertThat(temperatura.select("[data-continuacion]").eachAttr("data-continuacion"))
                .containsExactly("Temperatura · Exactitud (continuación)", "Temperatura · Repetibilidad (continuación)");
        // La banda estrecha se repite en cada parte.
        assertThat(hoja.select(".rs-hoja > table.rs-marco > thead header[data-banda-continua]")).hasSize(4);
    }

    @Test
    @DisplayName("las tablas: «Sí *» marcado, «−» en el error, las lecturas en rejilla y la gráfica de cada prueba")
    void tablas() {
        Document hoja = pintar(UnaCalibracion.termohigrometro());
        Element humedad = hoja.select(".rs-hoja[data-parte=parametro]").get(1);
        Element exactitud = humedad.select("table[data-partible]").get(0);

        assertThat(exactitud.select("thead th").eachText())
                .containsExactly("Punto", "Patrón", "Lectura", "E", "U", "EMP", "Conforme");
        assertThat(exactitud.select("tbody tr").get(1).select("td").eachText())
                .containsExactly("X2", "50", "48", "−2,0", "±2,1", "±3", "Sí *");
        assertThat(exactitud.select("tbody tr").get(1).select("[data-conforme] .cg-ast").text()).isEqualTo("*");

        Element repetibilidad = humedad.select("table[data-partible]").get(1);
        assertThat(repetibilidad.select("thead th").eachText()).containsExactly("Punto", "Patrón",
                "Lecturas del equipo, de la 1 a la 10", "Media", "E", "s", "U", "EMP", "Conf.");
        assertThat(repetibilidad.select("tbody tr").get(0).select("[data-lecturas] > span")).hasSize(10);
        assertThat(repetibilidad.selectFirst("[data-lecturas]").attr("style"))
                .isEqualTo("grid-template-columns: repeat(10, minmax(max-content, 1fr))");

        assertThat(humedad.select("[data-grafica]")).hasSize(2);
        assertThat(humedad.select("[data-grafica]").get(0).select("[data-punto-grafica]")).hasSize(5);
        assertThat(humedad.select("[data-grafica] figcaption").eachText())
                .containsOnly("E ± U de cada punto · banda gris: ±EMP del punto");
        // La leyenda del * en la nota de cada prueba que lo usa, y en la que no, no.
        assertThat(humedad.select("p.cg-nota").eachText()).containsExactly(
                "5 de 5 conformes, 5 con *. * |E| + U supera el EMP.",
                "3 de 3 conformes, 2 con *. * |E| + U supera el EMP.");
        Element temperatura = hoja.select(".rs-hoja[data-parte=parametro]").get(0);
        assertThat(temperatura.select("p.cg-nota").eachText())
                .containsExactly("5 de 5 conformes, ninguno con *.", "3 de 3 conformes, ninguno con *.");
    }

    @Test
    @DisplayName("un punto no conforme va en rojo y con su punto rojo en la gráfica")
    void noConforme() {
        UnaCalibracion base = UnaCalibracion.termohigrometro();
        java.util.UUID cuarto = base.plantilla().parametros().get(0).pruebas().get(0).puntos().get(3).id();
        Document hoja = pintar(base.conRegistro(registro -> new com.malphasos.malphasos.report.domain.serviceReport
                .calibration.CalibrationRecord(registro.condiciones(), registro.parametros().stream()
                .map(p -> new com.malphasos.malphasos.report.domain.serviceReport.calibration.ParameterRecord(
                        p.idParametro(), p.idUnidad(), p.resolucion(), p.patrones(), p.puntos().stream()
                        .map(punto -> punto.idPunto().equals(cuarto)
                                ? new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointRecord(
                                        punto.idPunto(), punto.lecturaPatron(), List.of(
                                        new com.malphasos.malphasos.report.domain.serviceReport.calibration.PointReading(
                                                1, new BigDecimal("28.5"))))
                                : punto)
                        .toList()))
                .toList())));

        Element fila = hoja.select("table[data-partible]").get(0).select("tbody tr").get(3);
        assertThat(fila.select("[data-conforme] .cg-no").text()).isEqualTo("No");
        assertThat(hoja.select("[data-grafica]").get(0).select("[data-fuera=si]")).hasSize(1);
    }

    @Test
    @DisplayName("la trazabilidad con ‡ en el patrón que decide, y su nota, solo con más de un patrón")
    void trazabilidad() {
        Document balanza = pintar(UnaCalibracion.balanza());

        assertThat(balanza.select("[data-trazabilidad] strong").eachText())
                .containsExactly("Pesa 5 kg ‡", "Pesa 10 kg", "Pesa 20 kg");
        assertThat(balanza.select("[data-nota-trazabilidad]").eachText())
                .containsExactly("‡ El patrón que decide la incertidumbre de masa: el de mayor U / k de los tres.");
        assertThat(balanza.select("[data-trazabilidad]").get(0).select("td").get(5).text())
                .isEqualTo("±0,012 kg · k = 2");

        Document termohigrometro = pintar(UnaCalibracion.termohigrometro());
        assertThat(termohigrometro.select("[data-trazabilidad] strong").eachText())
                .containsExactly("Termohigrómetro digital");
        assertThat(termohigrometro.select("[data-nota-trazabilidad]")).isEmpty();
        // Un patrón en dos parámetros: una fila, con los dos y la U de cada uno.
        assertThat(termohigrometro.select("[data-trazabilidad] td").get(4).select("span").eachText())
                .containsExactly("Temperatura", "Humedad relativa");
    }

    @Test
    @DisplayName("una prueba que mezcla nominal y patrón dice de cuál es cada referencia, debajo")
    void mezcla() {
        UnaCalibracion base = UnaCalibracion.termohigrometro();
        CalibrationSnapshot.Point primero = base.plantilla().parametros().get(0).pruebas().get(0).puntos().get(0);
        Document hoja = pintar(base.conPlantilla(plantilla -> new CalibrationSnapshot(plantilla.metodo(),
                plantilla.parametros().stream().map(p -> new CalibrationSnapshot.Parameter(p.id(), p.nombre(),
                        p.idUnidad(), p.unidad(), p.resolucionEnCero(), p.pruebas().stream()
                        .map(t -> new CalibrationSnapshot.Test(t.id(), t.forma(), t.repeticiones(), t.carga(),
                                t.puntos().stream().map(punto -> punto.id().equals(primero.id())
                                        ? new CalibrationSnapshot.Point(punto.id(), punto.orden(), new BigDecimal("19.4"),
                                                null, punto.emp(), false)
                                        : punto).toList()))
                        .toList())).toList(), plantilla.reglaDecision(), plantilla.calculo())));

        Element exactitud = hoja.select("table[data-partible]").get(0);
        assertThat(exactitud.selectFirst("[data-columna-referencia]").text()).isEqualTo("Referencia");
        assertThat(exactitud.select("tbody .cg-tipo").eachText())
                .containsExactly("nominal", "patrón", "patrón", "patrón", "patrón");
    }

    @Test
    @DisplayName("el cierre: resumen, incertidumbre, conformidad y firmas, sin garantía ni código de formato")
    void cierre() {
        Document hoja = pintar(UnaCalibracion.termohigrometro());
        Element cierre = hoja.selectFirst(".rs-hoja[data-parte=cierre]");

        assertThat(cierre.select("[data-resumen] tbody tr")).hasSize(3);
        assertThat(cierre.select("[data-total] td").eachText()).startsWith("Total", "16 de 16", "7");
        assertThat(cierre.selectFirst("[data-incertidumbre] .cg-p").text()).startsWith("La incertidumbre expandida U");
        assertThat(cierre.selectFirst("[data-leyenda-asterisco]").text()).startsWith("* Conforme, pero |E| + U supera");
        assertThat(cierre.select("[data-cierre] .rs-firmas")).hasSize(1);
        assertThat(texto(hoja, "[data-firma-profesional]")).isEqualTo("Ana Ruiz");
        assertThat(texto(hoja, "[data-reproduccion]")).isEqualTo("Este informe solo puede reproducirse completo; su"
                + " reproducción parcial requiere la autorización escrita de Servicios de Ejemplo S.A.S.");
        // Sin la aclaración de mantenimiento ni la garantía, en ningún sitio.
        assertThat(hoja.select("[data-aclaracion]")).isEmpty();
        assertThat(hoja.text()).doesNotContain("Garantía").doesNotContain("garantía")
                .doesNotContain("Mantenimiento realizado bajo el protocolo");
        // El pie, sin el código de formato.
        assertThat(estilos(hoja)).contains("content: 'Carrera 1 N.º 2-3, Ciudad de Ejemplo · 300 000 0000';")
                .doesNotContain("FT-002");
        assertThat(hoja.select("[data-borrador]")).isEmpty();
    }

    @Test
    @DisplayName("la aclaración de calibración sale si la empresa la tiene")
    void aclaracion() {
        CalibrationSheet base = hoja(UnaCalibracion.balanza());
        CalibrationSheet conAclaracion = new CalibrationSheet(base.borrador(), base.numero(), base.numeroOrden(),
                base.empresa(), base.logo(), base.lineaDelEquipo(), base.idReporte(), base.estado(), base.cliente(),
                base.equipo(), base.ingreso(), base.metodo(), base.condiciones(), base.trazabilidad(),
                base.notasTrazabilidad(), base.parametros(), base.resumen(), base.incertidumbre(), base.conformidad(),
                base.relato(), base.observaciones(), "Los resultados son del día de la calibración.",
                base.reproduccion(), base.firmas(), base.pie(), base.hojaDeVida());

        assertThat(texto(pintar(conAclaracion), "[data-aclaracion]"))
                .isEqualTo("Aclaración del proceso. Los resultados son del día de la calibración.");
    }

    @Test
    @DisplayName("un borrador lleva la marca de agua")
    void borrador() {
        Document hoja = pintar(UnaCalibracion.termohigrometro().borrador());

        assertThat(texto(hoja, "[data-borrador]")).isEqualTo("BORRADOR");
    }

    @Test
    @DisplayName("un parámetro con lecturas de una plantilla que ya no existe lo avisa")
    void obsoleto() {
        CalibrationSheet base = hoja(UnaCalibracion.termohigrometro().borrador());
        CalibrationSheet.Parametro primero = base.parametros().get(0);
        CalibrationSheet conAviso = new CalibrationSheet(base.borrador(), base.numero(), base.numeroOrden(),
                base.empresa(), base.logo(), base.lineaDelEquipo(), base.idReporte(), base.estado(), base.cliente(),
                base.equipo(), base.ingreso(), base.metodo(), base.condiciones(), base.trazabilidad(),
                base.notasTrazabilidad(), List.of(new CalibrationSheet.Parametro(primero.numero(), primero.nombre(),
                        primero.meta(), "Hay que volver a enviarlas.", primero.pruebas())),
                base.resumen(), base.incertidumbre(), base.conformidad(), base.relato(), base.observaciones(),
                base.aclaracion(), base.reproduccion(), base.firmas(), base.pie(), base.hojaDeVida());

        assertThat(texto(pintar(conAviso), "[data-obsoleto]")).isEqualTo("Hay que volver a enviarlas.");
    }

    @Test
    @DisplayName("R5 · la marca «Powered by MalphasOS» va en la caja del centro del margen, una sola vez")
    void laMarca() {
        String html = RENDERER.render(hoja(UnaCalibracion.termohigrometro()));

        assertThat(CajasDelMargen.caja(html, "bottom-center"))
                .containsEntry("content", "url('" + MARCA.dataUri() + "')")
                .containsEntry("width", "520px")
                .containsEntry("text-align", "right")
                // C5, C7 · cuerpo cero y sin vertical-align, como en el informe técnico.
                .containsEntry("font-size", "0")
                .doesNotContainKey("vertical-align");
        assertThat(html.split(Pattern.quote(MARCA.dataUri()), -1)).hasSize(2);
        // El pie de la calibración no queda vacío: la dirección y el teléfono, sin el código de formato.
        assertThat(CajasDelMargen.caja(html, "bottom-left"))
                .containsEntry("content", "'Carrera 1 N.º 2-3, Ciudad de Ejemplo · 300 000 0000'");
    }

    @Test
    @DisplayName("A3 · el mismo @page que el informe técnico: las tres cajas iguales, salvo el texto de la izquierda")
    void elMismoPieQueElTecnico() {
        String calibracion = RENDERER.render(hoja(UnaCalibracion.termohigrometro()));
        String tecnico = new ReportHtmlRenderer(motor(), "https://malphasos.example/", MARCA)
                .render(ReportSheetComposer.compose(new UnInforme().vista()));

        for (String caja : List.of("bottom-left", "bottom-center", "bottom-right")) {
            Map<String, String> suya = new java.util.LinkedHashMap<>(CajasDelMargen.caja(calibracion, caja));
            Map<String, String> delTecnico = new java.util.LinkedHashMap<>(CajasDelMargen.caja(tecnico, caja));
            if (caja.equals("bottom-left")) {
                assertThat(suya.remove("content")).isNotEqualTo(delTecnico.remove("content"));
            }
            assertThat(suya).as(caja).isNotEmpty().containsExactlyEntriesOf(delTecnico);
        }
        assertThat(CajasDelMargen.caja(calibracion, "bottom-left")).containsEntry("width", "410px");
        assertThat(CajasDelMargen.caja(calibracion, "bottom-right")).containsEntry("width", "100px");
        assertThat(CajasDelMargen.paginas(calibracion, "")).singleElement().asString()
                .contains("size: letter;").contains("margin: 0 0 30px;");
    }

    @Test
    @DisplayName("R5 · la marca está también en un borrador y con el pie vacío de una empresa sin configurar")
    void laMarcaEnTodoInforme() {
        CalibrationSheet base = hoja(UnaCalibracion.balanza());
        CalibrationSheet sinEmpresa = new CalibrationSheet(base.borrador(), base.numero(), base.numeroOrden(),
                null, null, base.lineaDelEquipo(), base.idReporte(), base.estado(), base.cliente(),
                base.equipo(), base.ingreso(), base.metodo(), base.condiciones(), base.trazabilidad(),
                base.notasTrazabilidad(), base.parametros(), base.resumen(), base.incertidumbre(), base.conformidad(),
                base.relato(), base.observaciones(), base.aclaracion(), base.reproduccion(), base.firmas(), "",
                base.hojaDeVida());

        for (CalibrationSheet hoja : List.of(hoja(UnaCalibracion.termohigrometro().borrador()), sinEmpresa)) {
            assertThat(CajasDelMargen.caja(RENDERER.render(hoja), "bottom-center"))
                    .containsEntry("content", "url('" + MARCA.dataUri() + "')");
        }
        assertThat(CajasDelMargen.caja(RENDERER.render(sinEmpresa), "bottom-left")).containsEntry("content", "''");
    }

    @Test
    @DisplayName("R10 · lleva tras el título sus dos <meta>: el autor es la empresa y el creador, MalphasOS con su versión")
    void lasPropiedadesDelPdf() {
        String html = RENDERER.render(hoja(UnaCalibracion.balanza()));
        Document cabeza = Jsoup.parse(html);
        Element titulo = cabeza.selectFirst("head > title");
        assertThat(titulo.nextElementSibling().attr("name")).isEqualTo("author");
        assertThat(titulo.nextElementSibling().nextElementSibling().attr("name")).isEqualTo("generator");
        assertThat(cabeza.select("head > meta[name=generator]")).singleElement()
                .extracting(e -> e.attr("content")).isEqualTo("MalphasOS 9.8.7");
        assertThat(PdfMetadata.fromHtml(html))
                .contains(new PdfMetadata("Servicios de Ejemplo S.A.S.", MARCA.creador()));
    }

    @Test
    @DisplayName("R11 · sin empresa, el creador sin autor")
    void lasPropiedadesSinEmpresa() {
        CalibrationSheet base = hoja(UnaCalibracion.balanza());
        CalibrationSheet sinEmpresa = new CalibrationSheet(base.borrador(), base.numero(), base.numeroOrden(),
                null, null, base.lineaDelEquipo(), base.idReporte(), base.estado(), base.cliente(),
                base.equipo(), base.ingreso(), base.metodo(), base.condiciones(), base.trazabilidad(),
                base.notasTrazabilidad(), base.parametros(), base.resumen(), base.incertidumbre(), base.conformidad(),
                base.relato(), base.observaciones(), base.aclaracion(), base.reproduccion(), base.firmas(), "",
                base.hojaDeVida());

        assertThat(PdfMetadata.fromHtml(RENDERER.render(sinEmpresa))).contains(new PdfMetadata(null, "MalphasOS 9.8.7"));
    }
}

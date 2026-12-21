package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * Lo que imprime el informe de las balanzas (lote B, 2026-12-15), leído en el HTML que Gotenberg convierte: el plato
 * y la repetibilidad en columnas de la maqueta {@code Gen-Balanza-2-Rep-A}. Y que termometría no cambia ni un
 * carácter.
 */
class CalibrationHtmlRendererScaleTest {

    private static final CalibrationHtmlRenderer RENDERER =
            new CalibrationHtmlRenderer(motor(), "https://malphasos.example/", new PoweredByMark("9.8.7"));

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

    private static String html(UnaCalibracion calibracion) {
        return RENDERER.render(hoja(calibracion));
    }

    private static Document pintar(UnaCalibracion calibracion) {
        return Jsoup.parse(html(calibracion));
    }

    /** La sección de la prueba con ese nombre. */
    private static Element seccion(Document hoja, String prueba) {
        return hoja.select("[data-prueba] section").stream()
                .filter(s -> s.selectFirst(".cg-cabeza h2").text().equals(prueba)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("las posiciones: el plato de 200 × 200 a la izquierda, con cada número en su círculo y su descripción")
    void elPlato() {
        Element posiciones = seccion(pintar(UnaCalibracion.bascula()), "Posiciones");

        Element plato = posiciones.selectFirst("[data-plato]");
        assertThat(plato).isNotNull();
        assertThat(plato.hasClass("cg-plato")).isTrue();
        Element svg = plato.selectFirst("figure.cg-plato__fig svg");
        assertThat(svg.attr("width")).isEqualTo("200");
        assertThat(svg.attr("height")).isEqualTo("200");
        assertThat(svg.attr("role")).isEqualTo("img");
        assertThat(svg.attr("aria-label")).isEqualTo("Plato de la balanza visto desde arriba, con 5 posiciones"
                + " numeradas: 1, centro; 2, adelante, izquierda; 3, atrás, izquierda; 4, atrás, derecha; 5, adelante,"
                + " derecha");
        assertThat(svg.select("[data-marca-plato] circle")).extracting(c -> c.attr("cx") + "," + c.attr("cy"))
                .containsExactly("100.00,100.00", "36.00,164.00", "36.00,36.00", "164.00,36.00", "164.00,164.00");
        assertThat(svg.select("[data-marca-plato] text").eachText()).containsExactly("1", "2", "3", "4", "5");
        // Los números en blanco, 15 px, sobre la tinta; los círculos siempre en tinta.
        assertThat(svg.select("[data-marca-plato] text")).allSatisfy(t -> {
            assertThat(t.attr("font-size")).isEqualTo("15");
            assertThat(t.attr("fill")).isEqualTo("#ffffff");
        });
        assertThat(svg.select("[data-marca-plato] circle")).allSatisfy(c -> assertThat(c.attr("fill")).isEqualTo("#201e1d"));
        assertThat(plato.selectFirst("figcaption").text()).isEqualTo("Plato visto desde arriba · frente abajo");
        assertThat(posiciones.selectFirst(".cg-cabeza span").text())
                .isEqualTo("una carga de 60,0 kg en 5 posiciones del plato");
        // Ni la gráfica ni la tabla genérica.
        assertThat(posiciones.select("[data-grafica]")).isEmpty();
        assertThat(posiciones.select(".cg-lado")).isEmpty();
    }

    @Test
    @DisplayName("la tabla del plato: el número aparte, en su círculo, y la tabla no se parte")
    void laTabla() {
        Element tabla = seccion(pintar(UnaCalibracion.bascula()), "Posiciones").selectFirst("[data-plato] table");

        assertThat(tabla.hasAttr("data-partible")).isFalse();
        assertThat(tabla.select("thead th").eachText())
                .containsExactly("N.º", "Posición", "Carga", "Lectura", "E", "U", "EMP", "Conforme");
        assertThat(tabla.select("tbody tr").stream().map(tr -> tr.select("td").eachText()).toList()).containsExactly(
                List.of("1", "Centro", "60,0", "60,0", "0,000", "±0,083", "±1", "Sí"),
                List.of("2", "Adelante, izquierda", "60,0", "60,0", "0,000", "±0,083", "±1", "Sí"),
                List.of("3", "Atrás, izquierda", "60,0", "60,0", "0,000", "±0,083", "±1", "Sí"),
                List.of("4", "Atrás, derecha", "60,0", "60,0", "0,000", "±0,083", "±1", "Sí"),
                List.of("5", "Adelante, derecha", "60,0", "59,9", "−0,100", "±0,083", "±1", "Sí"));
        assertThat(tabla.select("tbody td.cg-pos span")).hasSize(5);
        assertThat(seccion(pintar(UnaCalibracion.bascula()), "Posiciones").selectFirst("[data-plato] .cg-nota").text())
                .isEqualTo("5 de 5 conformes, ninguno con *. El número de cada fila es el del dibujo.");
    }

    @Test
    @DisplayName("una posición no conforme: «No» en rojo y negrita en la tabla; el plato sigue en tinta")
    void noConforme() {
        UnaCalibracion bascula = UnaCalibracion.bascula();
        Element posiciones = seccion(pintar(
                bascula.conLecturas(bascula.idPunto(CalibrationSnapshot.Test.POSICIONES, 4), "61.5")), "Posiciones");

        assertThat(posiciones.select("[data-plato] tbody tr").get(4).select("[data-conforme] .cg-no").text())
                .isEqualTo("No");
        assertThat(posiciones.select("[data-marca-plato] circle"))
                .allSatisfy(c -> assertThat(c.attr("fill")).isEqualTo("#201e1d"));
        assertThat(posiciones.select("[data-fuera]")).isEmpty();
    }

    @Test
    @DisplayName("un nombre de posición con marcado se escribe como texto, en la tabla y en la descripción del dibujo")
    void nombresEscapados() {
        UnaCalibracion base = UnaCalibracion.bascula().conPlantilla(p -> UnaCalibracion.conPosiciones(p,
                List.of("Centro <b>x</b>", "Adelante, izquierda\" onload=\"alert(1)", "Atrás, izquierda",
                        "Atrás, derecha", "Adelante, derecha <script>alert(1)</script>")));

        String html = html(base);
        Element posiciones = seccion(Jsoup.parse(html), "Posiciones");

        assertThat(html).doesNotContain("<script>alert(1)</script>").doesNotContain("<b>x</b>")
                .doesNotContain("\" onload=\"");
        assertThat(posiciones.select("[data-plato] tbody tr").get(0).select("td").get(1).text())
                .isEqualTo("Centro <b>x</b>");
        assertThat(posiciones.selectFirst("[data-plato] svg").attr("aria-label")).contains("1, centro <b>x</b>;")
                .contains("<script>alert(1)</script>");
        assertThat(posiciones.select("[data-plato] svg [onload]")).isEmpty();
    }

    @Test
    @DisplayName("la repetibilidad en columnas: lecturas a la izquierda, resultados al centro, gráfica de 200 a la derecha")
    void lasColumnas() {
        Element repetibilidad = seccion(pintar(UnaCalibracion.bascula()), "Repetibilidad");

        Element columnas = repetibilidad.selectFirst("[data-columnas]");
        assertThat(columnas.hasClass("cg-rep-a")).isTrue();
        assertThat(columnas.children()).extracting(Element::tagName).containsExactly("table", "div", "figure");
        assertThat(repetibilidad.select("table.cg-rep")).isEmpty();

        Element lecturas = columnas.child(0);
        assertThat(lecturas.hasAttr("data-partible")).isTrue();
        // La etiqueta y, debajo —un bloque aparte—, la referencia.
        assertThat(lecturas.select("thead th").stream().map(Element::ownText).toList())
                .containsExactly("Lectura", "X1", "X2", "X3");
        assertThat(lecturas.select("thead th .cg-debajo").eachText()).containsExactly("40,0", "80,0", "120,0");
        assertThat(lecturas.select("thead th").get(0).select(".cg-debajo")).isEmpty();
        assertThat(lecturas.select("tbody tr")).hasSize(10);
        assertThat(lecturas.select("tbody tr").get(9).select("td").eachText())
                .containsExactly("10", "40,0", "80,0", "120,0");

        Element resultados = columnas.child(1);
        assertThat(resultados.hasAttr("data-cola")).isTrue();
        assertThat(resultados.select("[data-resultados] thead th").stream().map(Element::ownText).toList())
                .containsExactly("Resultado", "X1", "X2", "X3");
        assertThat(resultados.select("[data-resultados] thead th .cg-debajo").eachText())
                .containsExactly("40,0", "80,0", "120,0");
        assertThat(resultados.select("[data-resultados] tbody tr").stream().map(tr -> tr.select("td").eachText())
                .toList()).containsExactly(
                        List.of("Media", "40,000", "80,000", "120,000"),
                        List.of("E", "0,000", "0,000", "0,000"),
                        List.of("s", "0,000", "0,000", "0,000"),
                        List.of("U", "±0,083", "±0,083", "±0,083"),
                        List.of("EMP", "±1", "±1", "±1"),
                        List.of("Conforme", "Sí", "Sí", "Sí"));
        assertThat(resultados.selectFirst("[data-resultados] tbody tr:last-child").hasClass("cg-total")).isTrue();
        assertThat(resultados.selectFirst(".cg-nota").text()).isEqualTo("3 de 3 conformes, ninguno con *.");

        Element grafica = columnas.child(2);
        assertThat(grafica.hasAttr("data-grafica")).isTrue();
        assertThat(grafica.selectFirst("svg").attr("width")).isEqualTo("200");
        assertThat(grafica.selectFirst("svg").attr("viewBox")).isEqualTo("0 0 200 150");
        assertThat(grafica.selectFirst("svg line").attr("x2")).isEqualTo("194");
        assertThat(grafica.selectFirst("figcaption").text()).isEqualTo("E ± U de cada punto · banda gris: ±EMP");
        // A quien no la ve se le dice entera: el aria-label no ocupa sitio.
        assertThat(grafica.selectFirst("svg").attr("aria-label"))
                .isEqualTo("E ± U de cada punto · banda gris: ±EMP del punto");
        // El título de continuación, por si la tabla de lecturas se parte.
        assertThat(repetibilidad.attr("data-continuacion")).isEqualTo("Masa · Repetibilidad (continuación)");
    }

    @Test
    @DisplayName("una carga no conforme y una con *: «No» en rojo y «Sí *» en la fila de conformidad")
    void conformidadEnColumnas() {
        UnaCalibracion bascula = UnaCalibracion.bascula();
        String[] lejos = new String[10];
        java.util.Arrays.fill(lejos, "81.5");
        Element resultados = seccion(pintar(bascula.conLecturas(
                bascula.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 1), lejos)), "Repetibilidad")
                .selectFirst("[data-resultados]");

        Element conforme = resultados.selectFirst("tbody tr.cg-total");
        assertThat(conforme.select("[data-conforme]").get(1).select(".cg-no").text()).isEqualTo("No");
        assertThat(conforme.select("[data-conforme]").get(0).select(".cg-no")).isEmpty();

        Element humedad = Jsoup.parse(html(UnaCalibracion.termohigrometro()
                        .conPlantilla(p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.BALANZAS))))
                .select(".rs-hoja[data-parte=parametro]").get(1);
        Element marcados = humedad.selectFirst("[data-resultados] tbody tr.cg-total");
        assertThat(marcados.select("[data-conforme]").eachText()).containsExactly("Sí *", "Sí", "Sí *");
        assertThat(marcados.select("[data-conforme] .cg-ast")).hasSize(2);
    }

    @Test
    @DisplayName("con todos los puntos libres, las lecturas en columnas con la fila «Patrón» en la cabecera, y los"
            + " resultados a la derecha con la media del equipo (2026-12-16, maqueta Gen-TH-2)")
    void libresConLaFilaDelPatron() {
        Element temperatura = Jsoup.parse(html(UnaCalibracion.termohigrometro()
                        .conPlantilla(p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.BALANZAS))))
                .select(".rs-hoja[data-parte=parametro]").get(0);

        assertThat(temperatura.select("[data-columnas]")).isEmpty();
        assertThat(temperatura.select("[data-apilada]")).isEmpty();
        Element lecturas = temperatura.selectFirst("[data-lecturas-con-referencia]");
        assertThat(lecturas.hasAttr("data-partible")).isTrue();
        assertThat(lecturas.select("thead tr")).hasSize(2);
        assertThat(lecturas.select("thead tr").get(0).select("th").eachText()).containsExactly("Lectura", "X1", "X2",
                "X3");
        // La fila del patrón va en la cabecera: se repite si la tabla se parte entre lecturas.
        Element patron = lecturas.selectFirst("thead tr[data-fila-referencia]");
        assertThat(patron.hasClass("cg-patron")).isTrue();
        // La primera celda es la cabecera de la fila, con su alcance: un lector de pantalla la anuncia en cada valor.
        assertThat(patron.child(0).tagName()).isEqualTo("th");
        assertThat(patron.child(0).attr("scope")).isEqualTo("row");
        assertThat(patron.children().eachText()).containsExactly("Patrón", "19,4", "21,4", "19,8");
        assertThat(lecturas.select("tbody tr")).hasSize(10);
        assertThat(lecturas.select("tbody tr").get(0).select("td").eachText())
                .containsExactly("1", "20,5", "22,5", "20,9");
        assertThat(lecturas.select("tbody tr").get(9).select("td").eachText())
                .containsExactly("10", "20,5", "22,5", "20,9");

        Element derecha = temperatura.selectFirst("[data-con-referencia] .cg-v-der");
        assertThat(derecha.hasAttr("data-cola")).isTrue();
        assertThat(derecha.select("[data-resultados] tbody tr")).extracting(tr -> tr.child(0).text())
                .containsExactly("Media del equipo", "E", "s", "U", "EMP", "Conforme");
        assertThat(derecha.select("[data-resultados] tbody tr").get(0).select("td.n").eachText())
                .containsExactly("20,48", "22,50", "20,85");
        assertThat(derecha.select("[data-resultados] tbody tr").get(1).select("td.n").eachText())
                .containsExactly("+1,08", "+1,10", "+1,05");
        assertThat(derecha.selectFirst("p.cg-nota").text()).isEqualTo("3 de 3 conformes, ninguno con *.");
        assertThat(derecha.selectFirst("[data-grafica] svg").attr("width")).isEqualTo("340");
        assertThat(derecha.selectFirst("[data-grafica] svg").attr("height")).isEqualTo("200");
        assertThat(seccion(Jsoup.parse(html(UnaCalibracion.termohigrometro()
                        .conPlantilla(p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.BALANZAS)))), "Repetibilidad")
                .selectFirst("[data-descripcion]").text())
                .isEqualTo("3 puntos · el patrón una vez y 10 lecturas del equipo por punto");
    }

    @Test
    @DisplayName("una prueba que mezcla nominal y patrón: la fila dice «Referencia» y cada valor, debajo, de cuál es")
    void mezclaEnColumnas() {
        UnaCalibracion libres = UnaCalibracion.termohigrometro()
                .conPlantilla(p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.BALANZAS));
        CalibrationSnapshot.Point primero = libres.plantilla().parametros().get(0).pruebas().get(1).puntos().get(0);
        UnaCalibracion mezcla = libres.conPlantilla(p -> UnaCalibracion.cambiarPruebas(p,
                CalibrationSnapshot.Test.REPETIBILIDAD, t -> new CalibrationSnapshot.Test(t.id(), t.forma(),
                        t.repeticiones(), t.carga(), t.puntos().stream()
                                .map(punto -> punto.id().equals(primero.id())
                                        ? new CalibrationSnapshot.Point(punto.id(), punto.orden(),
                                                new java.math.BigDecimal("20.5"), null, punto.emp(), false)
                                        : punto)
                                .toList())));

        Element lecturas = Jsoup.parse(html(mezcla)).select(".rs-hoja[data-parte=parametro]").get(0)
                .selectFirst("[data-lecturas-con-referencia]");
        Element referencia = lecturas.selectFirst("thead tr[data-fila-referencia]");

        assertThat(referencia.child(0).text()).isEqualTo("Referencia");
        assertThat(referencia.child(0).tagName()).isEqualTo("th");
        assertThat(referencia.select("td").stream().map(td -> td.select(".cg-tipo").eachText()).toList())
                .containsExactly(List.of("nominal"), List.of("patrón"), List.of("patrón"));
        assertThat(referencia.select("td").stream().map(Element::ownText).toList())
                .containsExactly("20,5", "21,4", "19,8");
    }

    @Test
    @DisplayName("termometría: la exactitud igual, carácter a carácter, que sin familia; la repetibilidad con puntos"
            + " libres, en columnas con la fila del patrón (2026-12-16)")
    void termometria() {
        Document con = pintar(UnaCalibracion.termohigrometro().conPlantilla(p -> UnaCalibracion.enFamilia(p,
                "TERMOMETRIA")));
        Document sin = pintar(UnaCalibracion.termohigrometro());

        assertThat(seccion(con, "Exactitud").outerHtml()).isEqualTo(seccion(sin, "Exactitud").outerHtml());
        assertThat(con.select("[data-con-referencia]")).hasSize(2);
        assertThat(sin.select("[data-con-referencia]")).isEmpty();
        assertThat(seccion(sin, "Repetibilidad").select("table.cg-rep")).hasSize(1);
    }

    @Test
    @DisplayName("una balanza sin familia —cerrada antes del lote B— se imprime con el diseño genérico, sin plato")
    void sinFamilia() {
        Document hoja = pintar(UnaCalibracion.bascula().conPlantilla(p -> UnaCalibracion.enFamilia(p, null)));

        assertThat(hoja.select("[data-plato]")).isEmpty();
        assertThat(seccion(hoja, "Posiciones").select("[data-grafica]")).hasSize(1);
        assertThat(seccion(hoja, "Posiciones").select("table[data-partible] tbody tr").get(0).child(0).text())
                .isEqualTo("1 · Centro");
    }

    @Test
    @DisplayName("una balanza analitica: el eje de la grafica se corre para que «+0,001» y «−0,001» salgan enteros,"
            + " con su signo, y el termohigrometro de siempre sigue con el eje en 34")
    void elEjeNoCortaElSigno() {
        Element svg = pintar(UnaCalibracion.repetibilidadEnGramos("0.0001", "0.0003", "0.001",
                List.of("100", "199.9", "200"))).selectFirst("[data-grafica] svg");

        List<Element> etiquetas = svg.select("text[text-anchor=end]");
        assertThat(etiquetas).extracting(Element::text).containsExactly("0", "+0,001", "−0,001");
        assertThat(etiquetas).allSatisfy(t -> assertThat(t.attr("x")).isEqualTo("39"));
        assertThat(svg.select("line").stream().filter(l -> l.attr("x1").equals(l.attr("x2"))
                && l.attr("y1").equals(String.valueOf(CalibrationSheet.Grafica.ARRIBA))).findFirst().orElseThrow()
                .attr("x1")).isEqualTo("44");

        Element siempre = pintar(UnaCalibracion.termohigrometro()).selectFirst("[data-grafica] svg");
        assertThat(siempre.select("text[text-anchor=end]")).allSatisfy(t -> assertThat(t.attr("x")).isEqualTo("29"));
    }
}

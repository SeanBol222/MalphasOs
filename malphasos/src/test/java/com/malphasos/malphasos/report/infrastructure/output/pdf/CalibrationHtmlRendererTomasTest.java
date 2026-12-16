package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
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
 * La repetibilidad con el patrón en cada toma en el HTML que Gotenberg convierte (2026-12-15, maqueta
 * {@code Gen-TH-2}): la tabla de las tomas, que el guion de paginación puede partir, y a su derecha la cola con los
 * resultados, la nota y la gráfica de 340 × 200.
 */
class CalibrationHtmlRendererTomasTest {

    private static final CalibrationHtmlRenderer RENDERER =
            new CalibrationHtmlRenderer(motor(), "https://malphasos.example/");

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

    private static Document pintar(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return Jsoup.parse(RENDERER.render(CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion())));
    }

    private static Element temperatura() {
        return pintar(UnaCalibracion.termohigrometroPorToma()).select(".rs-hoja[data-parte=parametro]").get(0)
                .selectFirst("[data-tomas]");
    }

    @Test
    @DisplayName("la tabla de las tomas: «Lectura» en dos filas, cada punto centrado sobre «Patrón» y «Equipo», y una"
            + " fila por toma; es la que se parte")
    void lasTomas() {
        Element tomas = temperatura().selectFirst("table[data-lecturas-tomas]");

        assertThat(tomas.hasAttr("data-partible")).isTrue();
        assertThat(tomas.hasClass("cg-tomas")).isTrue();
        List<Element> cabeza = tomas.select("thead tr");
        assertThat(cabeza).hasSize(2);
        assertThat(cabeza.get(0).select("th")).extracting(Element::text).containsExactly("Lectura", "X1", "X2", "X3");
        assertThat(cabeza.get(0).selectFirst("th").attr("rowspan")).isEqualTo("2");
        assertThat(cabeza.get(0).select("th.cg-par")).allSatisfy(th -> assertThat(th.attr("colspan")).isEqualTo("2"));
        assertThat(cabeza.get(1).select("th")).extracting(Element::text)
                .containsExactly("Patrón", "Equipo", "Patrón", "Equipo", "Patrón", "Equipo");
        assertThat(tomas.select("tbody tr[data-toma]")).hasSize(10);
        assertThat(tomas.select("tbody tr").get(3).select("td")).extracting(Element::text)
                .containsExactly("4", "19,3", "20,4", "21,4", "22,5", "19,7", "20,5");
        // El hueco antes de cada punto va en su primera columna, no por la paridad de la columna.
        assertThat(tomas.select("tbody tr").get(0).select("td.cg-ini")).hasSize(3);
    }

    @Test
    @DisplayName("la cola: los resultados con la media del patrón y la del equipo, la nota y la gráfica de 340 × 200")
    void laCola() {
        Element cola = temperatura().selectFirst(".cg-v-der[data-cola]");

        Element resultados = cola.selectFirst("table[data-resultados]");
        assertThat(resultados.select("tbody tr").stream().map(tr -> tr.child(0).text()).toList())
                .containsExactly("Media del patrón", "Media del equipo", "E", "s", "U", "EMP", "Conforme");
        assertThat(resultados.select("[data-media-patron]").eachText()).containsExactly("19,40", "21,40", "19,80");
        assertThat(cola.selectFirst(".cg-nota").text()).isEqualTo("3 de 3 conformes, ninguno con *.");
        Element svg = cola.selectFirst("figure[data-grafica] svg");
        assertThat(svg.attr("width")).isEqualTo("340");
        assertThat(svg.attr("height")).isEqualTo("200");
        assertThat(svg.attr("viewBox")).isEqualTo("0 0 340 200");
        assertThat(svg.select("circle[data-punto-grafica]")).hasSize(3)
                .allSatisfy(c -> assertThat(c.attr("r")).isEqualTo("6"));
        assertThat(svg.select("text[text-anchor=middle]")).allSatisfy(t -> assertThat(t.attr("y")).isEqualTo("192"));
    }

    @Test
    @DisplayName("la frase de la incertidumbre dice que en la repetibilidad entra la media de las diferencias")
    void laIncertidumbre() {
        assertThat(pintar(UnaCalibracion.termohigrometroPorToma()).text())
                .contains("en la repetibilidad la de la media de las diferencias entre el equipo y el patrón (s / √n)");
    }

    @Test
    @DisplayName("en renglones, la celda de un punto con el patrón en cada toma lleva «Patrón» y «Equipo», cada uno con"
            + " su rejilla; la de un punto sin él, la de siempre")
    void enRenglones() {
        Element repetibilidad = pintar(UnaCalibracion.termohigrometroPorToma()
                        .conPlantilla(p -> UnaCalibracion.enFamilia(p, null)))
                .select(".rs-hoja[data-parte=parametro]").get(0).select("table.cg-rep").get(0);

        Element celda = repetibilidad.selectFirst("tbody tr [data-tomas-del-punto]");
        assertThat(celda.select(".cg-quien").eachText()).containsExactly("Patrón", "Equipo");
        assertThat(celda.select("[data-lecturas-patron] > span")).hasSize(10);
        assertThat(celda.select("[data-lecturas] > span")).hasSize(10);
        assertThat(celda.selectFirst("[data-lecturas-patron]").attr("style"))
                .isEqualTo("grid-template-columns: repeat(5, minmax(max-content, 1fr))");
        assertThat(celda.selectFirst("[data-lecturas]").attr("style"))
                .isEqualTo("grid-template-columns: repeat(5, minmax(max-content, 1fr))");
        assertThat(repetibilidad.select("thead th").get(1).text()).isEqualTo("Media del patrón");

        Element bascula = pintar(UnaCalibracion.bascula().conPlantilla(p -> UnaCalibracion.enFamilia(p, null)))
                .select("table.cg-rep").get(0);
        assertThat(bascula.select("[data-tomas-del-punto]")).isEmpty();
        assertThat(bascula.select("tbody tr").get(0).select("td.cg-lc > [data-lecturas]")).hasSize(1);
    }
}

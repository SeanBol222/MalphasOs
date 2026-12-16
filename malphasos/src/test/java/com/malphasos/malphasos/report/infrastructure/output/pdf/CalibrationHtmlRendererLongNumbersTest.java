package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Columnas;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Prueba;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * Lo que imprime el informe de una balanza con números largos (2026-12-16, maqueta {@code Gen-Balanza-2-Largos}),
 * leído en el HTML que Gotenberg convierte: la exactitud con la gráfica de 220, las posiciones con menos relleno y la
 * repetibilidad apilada. Y que lo que hoy cabe sale idéntico, byte a byte.
 */
class CalibrationHtmlRendererLongNumbersTest {

    private static final CalibrationHtmlRenderer RENDERER =
            new CalibrationHtmlRenderer(motor(), "http://localhost:5173");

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

    /** La sección de la prueba con ese nombre. */
    private static Element seccion(Document hoja, String prueba) {
        return hoja.select("[data-prueba] section").stream()
                .filter(s -> s.selectFirst(".cg-cabeza h2").text().equals(prueba)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("la repetibilidad apilada de la maqueta: las lecturas en columnas, partibles, con la gráfica de 300 y su"
            + " nota a la derecha; debajo los resultados, una fila por punto; la gráfica y los resultados, de la cola")
    void apilada() {
        Element repetibilidad = seccion(pintar(UnaCalibracion.cincoDecimales()), "Repetibilidad");

        Element apilada = repetibilidad.selectFirst("[data-apilada]");
        assertThat(apilada).isNotNull();
        assertThat(repetibilidad.select("[data-columnas], table.cg-rep, [data-tomas]")).isEmpty();
        assertThat(apilada.children()).hasSize(2);

        Element lado = apilada.child(0);
        assertThat(lado.hasClass("cg-apilada__lado")).isTrue();
        Element lecturas = lado.child(0);
        assertThat(lecturas.is("table.cg-t.cg-largas[data-partible]")).isTrue();
        assertThat(lecturas.select("thead th").eachText())
                .containsExactly("Lectura", "X1100,00000", "X2200,00000", "X3220,00000");
        assertThat(lecturas.select("thead th .cg-debajo").eachText())
                .containsExactly("100,00000", "200,00000", "220,00000");
        assertThat(lecturas.select("tbody tr[data-lectura]")).hasSize(10);
        assertThat(lecturas.select("tbody tr").first().select("td").eachText())
                .containsExactly("1", "99,99996", "199,99996", "219,99996");
        assertThat(lecturas.select("tbody tr").last().select("td").eachText())
                .containsExactly("10", "100,00005", "200,00005", "220,00005");

        Element derecha = lado.child(1);
        assertThat(derecha.hasAttr("data-cola")).isTrue();
        assertThat(derecha.child(0).is("figure[data-grafica]")).isTrue();
        assertThat(derecha.selectFirst("svg").attr("width")).isEqualTo("300");
        assertThat(derecha.selectFirst("figcaption").text())
                .isEqualTo("E ± U de cada punto · banda gris: ±EMP del punto");
        assertThat(derecha.selectFirst("p.cg-nota").text()).isEqualTo("3 de 3 conformes, ninguno con *.");

        Element resultados = apilada.child(1);
        assertThat(resultados.is("table.cg-t[data-cola]")).isTrue();
        assertThat(resultados.hasAttr("data-partible")).isFalse();
        assertThat(resultados.select("thead th").eachText())
                .containsExactly("Resultado", "Nominal", "Media", "E", "s", "U", "EMP", "Conforme");
        assertThat(resultados.select("tbody tr")).extracting(tr -> tr.select("td").eachText()).containsExactly(
                List.of("X1", "100,00000", "100,000005", "+0,000005", "0,000030", "±0,000025", "±0,0001", "Sí"),
                List.of("X2", "200,00000", "200,000005", "+0,000005", "0,000030", "±0,000025", "±0,0001", "Sí"),
                List.of("X3", "220,00000", "220,000005", "+0,000005", "0,000030", "±0,000025", "±0,0001", "Sí"));
        // Solo la tabla de lecturas se parte: el guion parte la primera tabla partible de la prueba.
        assertThat(repetibilidad.select("table[data-partible]")).containsExactly(lecturas);
    }

    @Test
    @DisplayName("la exactitud larga con la gráfica de 220 y su leyenda estrecha; las posiciones de cinco decimales como"
            + " hoy, y las de seis con menos relleno")
    void exactitudYPosiciones() {
        Document cinco = pintar(UnaCalibracion.cincoDecimales());
        Element lado = seccion(cinco, "Exactitud").selectFirst("div.cg-lado");
        assertThat(lado.classNames()).containsExactly("cg-lado", "cg-lado--largos");
        assertThat(lado.selectFirst("svg").attr("width")).isEqualTo("220");
        assertThat(lado.selectFirst("figcaption").text()).isEqualTo("E ± U de cada punto · banda gris: ±EMP");
        assertThat(seccion(cinco, "Posiciones").selectFirst("[data-plato]").classNames()).containsExactly("cg-plato");

        Document seis = pintar(UnaCalibracion.seisDecimales());
        assertThat(seccion(seis, "Posiciones").selectFirst("[data-plato]").classNames())
                .containsExactly("cg-plato", "cg-plato--largos");
        assertThat(seccion(seis, "Posiciones").select("[data-punto]")).hasSize(5);
    }

    @Test
    @DisplayName("un punto no conforme y uno con *: «No» en rojo y «Sí *» en la tabla de resultados apilada")
    void noConformeYAsterisco() {
        UnaCalibracion base = UnaCalibracion.cincoDecimales();
        String[] lejos = new String[10];
        Arrays.fill(lejos, "200.00020");
        String[] alBorde = new String[10];
        Arrays.fill(alBorde, "220.00009");
        base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 1), lejos);
        base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, 2), alBorde);

        Element resultados = seccion(pintar(base), "Repetibilidad").selectFirst("[data-resultados-apilados]");
        List<Element> conformes = resultados.select("td[data-conforme]");

        assertThat(conformes.get(0).text()).isEqualTo("Sí");
        assertThat(conformes.get(1).selectFirst(".cg-no").text()).isEqualTo("No");
        assertThat(conformes.get(2).text()).isEqualTo("Sí *");
        assertThat(conformes.get(2).selectFirst(".cg-ast").text()).isEqualTo("*");
    }

    @Test
    @DisplayName("un borrador sin lecturas de repetibilidad: apilada, sin gráfica, con «Sin resultados.» y rayas")
    void borradorSinLecturas() {
        UnaCalibracion base = UnaCalibracion.seisDecimales().borrador();
        for (int i = 0; i < 3; i++) {
            base = base.conLecturas(base.idPunto(CalibrationSnapshot.Test.REPETIBILIDAD, i));
        }

        Element apilada = seccion(pintar(base), "Repetibilidad").selectFirst("[data-apilada]");

        assertThat(apilada.select("figure")).isEmpty();
        assertThat(apilada.selectFirst("p.cg-nota").text()).isEqualTo("Sin resultados.");
        assertThat(apilada.select("[data-lecturas-apiladas] tbody td.n")).allSatisfy(
                td -> assertThat(td.text()).isEqualTo("—"));
        assertThat(apilada.select("[data-resultados-apilados] tbody tr").first().select("td").eachText())
                .containsExactly("X1", "500,000000", "—", "—", "—", "—", "±0,00001", "—");
    }

    @Test
    @DisplayName("una referencia «Patrón» —un cerrado sin nominal—: bajo «Lectura» y como cabecera de la referencia")
    void referenciaPatron() {
        CalibrationSheet hoja = conRepetibilidad(hoja(UnaCalibracion.cincoDecimales()), prueba -> new Prueba(
                prueba.nombre(), prueba.descripcion(), true, prueba.columnaPunto(), "Patrón", prueba.columnaLecturas(),
                prueba.columnasLectura(), prueba.filas(), prueba.nota(), prueba.grafica(), null,
                new Columnas(prueba.columnas().cargas(), prueba.columnas().lecturas(), "Patrón"), null, true));

        Element apilada = seccion(pintar(hoja), "Repetibilidad").selectFirst("[data-apilada]");

        assertThat(apilada.selectFirst("[data-lecturas-apiladas] thead th").text()).isEqualTo("LecturaPatrón");
        assertThat(apilada.selectFirst("[data-lecturas-apiladas] thead th .cg-debajo").text()).isEqualTo("Patrón");
        assertThat(apilada.selectFirst("[data-resultados-apilados] [data-columna-referencia]").text())
                .isEqualTo("Patrón");
    }

    /** La misma hoja con su repetibilidad cambiada. */
    private static CalibrationSheet conRepetibilidad(CalibrationSheet hoja, UnaryOperator<Prueba> cambio) {
        CalibrationSheet.Parametro parametro = hoja.parametros().get(0);
        List<Prueba> pruebas = parametro.pruebas().stream().map(p -> p.repetibilidad() ? cambio.apply(p) : p).toList();

        return new CalibrationSheet(hoja.borrador(), hoja.numero(), hoja.numeroOrden(), hoja.empresa(), hoja.logo(),
                hoja.lineaDelEquipo(), hoja.idReporte(), hoja.estado(), hoja.cliente(), hoja.equipo(), hoja.ingreso(),
                hoja.metodo(), hoja.condiciones(), hoja.trazabilidad(), hoja.notasTrazabilidad(),
                List.of(new CalibrationSheet.Parametro(parametro.numero(), parametro.nombre(), parametro.meta(),
                        parametro.aviso(), pruebas)),
                hoja.resumen(), hoja.incertidumbre(), hoja.conformidad(), hoja.relato(), hoja.observaciones(),
                hoja.aclaracion(), hoja.reproduccion(), hoja.firmas(), hoja.pie(), hoja.hojaDeVida());
    }

    /**
     * Los informes que ya cabían, y su cuerpo del HTML —desde {@code <body}— como lo producía {@code main} antes de los
     * números largos (generado sobre {@code e2a34615} el 2026-12-16; estos archivos se volvieron a generar sobre
     * {@code 6d24fa0c}, la punta de los números largos, y dan los mismos SHA-256 que esta prueba fijaba). La cabeza sí
     * cambia, porque los estilos nuevos van en la hoja de estilos de todos. Si uno falla, el informe de un equipo que no
     * tiene números largos dejó de imprimirse igual, y la diferencia se ve contra el archivo.
     */
    private static Map<String, Supplier<UnaCalibracion>> queYaCabian() {
        Map<String, Supplier<UnaCalibracion>> casos = new LinkedHashMap<>();
        casos.put("bascula", UnaCalibracion::bascula);
        casos.put("bascula-borrador", () -> UnaCalibracion.bascula().borrador());
        casos.put("bascula-30", () -> UnaCalibracion.bascula(30));
        casos.put("bascula-sin-familia",
                () -> UnaCalibracion.bascula().conPlantilla(p -> UnaCalibracion.enFamilia(p, null)));
        casos.put("balanza", () -> UnaCalibracion.balanza().conPlantilla(
                p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.BALANZAS)));
        casos.put("analitica", UnaCalibracion::analitica);
        casos.put("analitica-borrador", () -> UnaCalibracion.analitica().borrador());
        casos.put("de-cinco-kilos", UnaCalibracion::deCincoKilos);
        casos.put("de-cinco-kilos-borrador", () -> UnaCalibracion.deCincoKilos().borrador());
        casos.put("repetibilidad-0-0001",
                () -> UnaCalibracion.repetibilidadEnGramos("0.0001", "0.0003", "0.001", List.of("100", "199.9", "200")));
        casos.put("repetibilidad-0-01",
                () -> UnaCalibracion.repetibilidadEnGramos("0.01", "0.05", "0.5", List.of("1000", "2500", "5000")));
        casos.put("exactitud-y-repetibilidad", () -> UnaCalibracion.exactitudYRepetibilidad(5, 3, 10));

        return casos;
    }

    /** Los de termometría, que aún se fijan por su SHA-256 desde {@code <body}. */
    private static Map<String, Supplier<UnaCalibracion>> deTermometria() {
        Map<String, Supplier<UnaCalibracion>> casos = new LinkedHashMap<>();
        casos.put("e0ad4d463e3ae8d644bf48043c873d5a78633826c903a7de582eca44e0d8d38e",
                () -> UnaCalibracion.termohigrometro().conPlantilla(
                        p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.TERMOMETRIA)));
        casos.put("8ccf05dee86c7ea19630e328a7320a7e56e8578cdeeeb16db254b07f85c235d7",
                UnaCalibracion::termohigrometroPorToma);
        casos.put("c369f7432cde3869a51c2aeb8290e4cd462b366dc9df3e5c8a1138be665ea047",
                () -> UnaCalibracion.termohigrometroPorToma().borrador());

        return casos;
    }

    private static String referencia(String nombre) throws IOException {
        try (InputStream entrada = CalibrationHtmlRendererLongNumbersTest.class.getResourceAsStream(
                "/report/calibracion-sin-cambio/" + nombre + ".html")) {
            assertThat(entrada).describedAs("el cuerpo guardado de «%s»", nombre).isNotNull();
            return new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String sha256(String texto) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException imposible) {
            throw new IllegalStateException(imposible);
        }
    }

    @Test
    @DisplayName("lo que hoy cabe sale idéntico, byte a byte: la báscula de la maqueta, la analítica de 0,0001 g hasta"
            + " 200 g, la de 0,01 g hasta 5000 g, termometría y los informes sin familia, cerrados y en borrador")
    void loQueCabeIgual() throws IOException {
        for (Map.Entry<String, Supplier<UnaCalibracion>> caso : queYaCabian().entrySet()) {
            String html = RENDERER.render(hoja(caso.getValue().get()));
            String cuerpo = html.substring(html.indexOf("<body"));

            assertThat(cuerpo).as(caso.getKey()).isEqualTo(referencia(caso.getKey()));
            assertThat(cuerpo).doesNotContain("cg-lado--largos", "cg-plato--largos", "data-apilada");
        }
        for (Map.Entry<String, Supplier<UnaCalibracion>> caso : deTermometria().entrySet()) {
            String html = RENDERER.render(hoja(caso.getValue().get()));
            String cuerpo = html.substring(html.indexOf("<body"));

            assertThat(sha256(cuerpo)).isEqualTo(caso.getKey());
            assertThat(cuerpo).doesNotContain("cg-lado--largos", "cg-plato--largos", "data-apilada");
        }
    }
}

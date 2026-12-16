package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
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
 * leído en el HTML que Gotenberg convierte: la exactitud con la gráfica de 220 y las posiciones con menos relleno. Y que
 * lo que hoy cabe sale idéntico, byte a byte.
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

    /**
     * El cuerpo del HTML de los informes que ya cabían, como lo producía {@code main} antes de los números largos
     * (generado sobre {@code e2a34615} el 2026-12-16): su SHA-256 desde {@code <body}. La cabeza sí cambia, porque
     * los estilos nuevos van en la hoja de estilos de todos. Si una de estas falla, el informe de un equipo que no
     * tiene números largos dejó de imprimirse igual.
     */
    private static Map<String, Supplier<UnaCalibracion>> queYaCabian() {
        Map<String, Supplier<UnaCalibracion>> casos = new LinkedHashMap<>();
        casos.put("f3dc3a4df1cbf690c6b00b9e4bb3476cf23046b641a006a21476481969241744", UnaCalibracion::bascula);
        casos.put("a55e9f569fc6082aaf4ca9dcd10df6a5466e105dbb9d600b79494df9daf4bc30",
                () -> UnaCalibracion.bascula().borrador());
        casos.put("acb3d095b25ba03f8a6430c7c298776aff5aa1b6cbcd89700730edf46b96eadb", () -> UnaCalibracion.bascula(30));
        casos.put("bd04f9ddf0bf2d16cb9176f63673e6315f0616131291bf18b0be4ecee2b2341e",
                () -> UnaCalibracion.bascula().conPlantilla(p -> UnaCalibracion.enFamilia(p, null)));
        casos.put("2810f8447adcb360d7856845123eaf98a86f45852e285842f1f0e8157b982fe2",
                () -> UnaCalibracion.balanza().conPlantilla(
                        p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.BALANZAS)));
        casos.put("e0ad4d463e3ae8d644bf48043c873d5a78633826c903a7de582eca44e0d8d38e",
                () -> UnaCalibracion.termohigrometro().conPlantilla(
                        p -> UnaCalibracion.enFamilia(p, CalibrationSnapshot.TERMOMETRIA)));
        casos.put("8ccf05dee86c7ea19630e328a7320a7e56e8578cdeeeb16db254b07f85c235d7",
                UnaCalibracion::termohigrometroPorToma);
        casos.put("c369f7432cde3869a51c2aeb8290e4cd462b366dc9df3e5c8a1138be665ea047",
                () -> UnaCalibracion.termohigrometroPorToma().borrador());
        casos.put("8b7602a6a629c25786f9f2398d5be05ef460c236d27fef133b141862e5a66bb9", UnaCalibracion::analitica);
        casos.put("07e4802a4843e13f8a281a5c6de0106de136656977c622c5174ff36be988d94a",
                () -> UnaCalibracion.analitica().borrador());
        casos.put("a0d921d3005a3251a787d7b042d4fc9e1fd3edec54a05c671e0ac5e98bdbe5f3", UnaCalibracion::deCincoKilos);
        casos.put("4dc2fd9f8344f5b7f85e65ed92ec214ad298c18958c624736ca0f8b06017fe91",
                () -> UnaCalibracion.deCincoKilos().borrador());
        casos.put("b5e29986927cdba963c93718852e782c43f9a316c8580b60840eab1ecfab5cfb",
                () -> UnaCalibracion.repetibilidadEnGramos("0.0001", "0.0003", "0.001", List.of("100", "199.9", "200")));
        casos.put("1e44b7222568bc5dfa845a707ce9cad5fc16d9bf7efadf1eb53df93354dd205b",
                () -> UnaCalibracion.repetibilidadEnGramos("0.01", "0.05", "0.5", List.of("1000", "2500", "5000")));
        casos.put("1cff7d18c693acec1473e1a627418306073597bd5ce338b1c4f04d1ab315cf23",
                () -> UnaCalibracion.exactitudYRepetibilidad(5, 3, 10));

        return casos;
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
    void loQueCabeIgual() {
        for (Map.Entry<String, Supplier<UnaCalibracion>> caso : queYaCabian().entrySet()) {
            String html = RENDERER.render(hoja(caso.getValue().get()));
            String cuerpo = html.substring(html.indexOf("<body"));

            assertThat(sha256(cuerpo)).isEqualTo(caso.getKey());
            assertThat(cuerpo).doesNotContain("cg-lado--largos", "cg-plato--largos");
        }
    }
}

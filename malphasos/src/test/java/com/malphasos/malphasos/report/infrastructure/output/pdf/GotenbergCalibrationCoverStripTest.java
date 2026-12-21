package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.report.domain.serviceReport.calibration.CalibrationSnapshot;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergDelCompose;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.GotenbergPdfConverter;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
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
 * La franja de estado de la portada de un borrador (2026-12-16, defecto de antes que el usuario aprobó corregir):
 * «3 de 3 · 10 sin resultado» iba entero sin partir, no cabía en su cuarta parte de la franja, y Chromium encogía el
 * PDF entero. Ahora se parte antes del «·», y ni «3 de 3» ni «10 sin resultado» se parten.
 */
@Testcontainers
class GotenbergCalibrationCoverStripTest {

    @Container
    private static final GenericContainer<?> GOTENBERG = GotenbergDelCompose.contenedor();

    private static final char SIN_PARTIR = ' ';

    private static CalibrationHtmlRenderer renderer;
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
        renderer = new CalibrationHtmlRenderer(motor(), "http://localhost:5173", new PoweredByMark("9.8.7"));
        GotenbergPdfConverter conversor =
                new GotenbergPdfConverter("http://" + GOTENBERG.getHost() + ":" + GOTENBERG.getMappedPort(3000));
        adaptador = new GotenbergReportPdfAdapter(
                new PrintableReportRenderer(new ReportHtmlRenderer(motor(), "http://localhost:5173",
                        new PoweredByMark("9.8.7")), renderer),
                conversor);
    }

    private static CalibrationSheet hoja(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());
    }

    /** La báscula de la maqueta en borrador, sin ninguna lectura en la exactitud ni en las posiciones: diez puntos. */
    private static UnaCalibracion diezSinLecturas() {
        UnaCalibracion vacia = UnaCalibracion.bascula().borrador();
        for (String forma : java.util.List.of(CalibrationSnapshot.Test.EXACTITUD, CalibrationSnapshot.Test.POSICIONES)) {
            int puntos = vacia.plantilla().parametros().get(0).pruebas().stream()
                    .filter(t -> forma.equals(t.forma())).findFirst().orElseThrow().puntos().size();
            for (int i = 0; i < puntos; i++) {
                vacia = vacia.conLecturas(vacia.idPunto(forma, i));
            }
        }

        return vacia;
    }

    @Test
    @DisplayName("un borrador con diez puntos sin lecturas: «3 de 3 · 10 sin resultado» se parte antes del punto, sin"
            + " partir sus dos mitades, y la hoja no se encoge: las cifras miden 12 px")
    void seParteAntesDelPunto() {
        CalibrationSheet hoja = hoja(diezSinLecturas());
        assertThat(hoja.estado().conformes()).isEqualTo("3 de 3 · 10 sin resultado");

        Element franja = Jsoup.parse(renderer.render(hoja)).selectFirst("[data-conformes]");
        assertThat(franja.wholeText()).isEqualTo("3" + SIN_PARTIR + "de" + SIN_PARTIR + "3 ·" + SIN_PARTIR + "10"
                + SIN_PARTIR + "sin" + SIN_PARTIR + "resultado");

        byte[] pdf = adaptador.render(hoja);
        assertThat(GotenbergCalibrationWithReferenceTest.cifraMasPequena(pdf, 2, -1)).as("el ancho de una cifra, en px")
                .isCloseTo(6.82, within(0.05));
    }

    @Test
    @DisplayName("un cerrado no cambia: «16 de 16 · 7 con *», con la parte de los asteriscos como antes")
    void unCerradoNoCambia() {
        Element franja = Jsoup.parse(renderer.render(hoja(UnaCalibracion.termohigrometro())))
                .selectFirst("[data-conformes]");

        assertThat(franja.wholeText()).isEqualTo("16" + SIN_PARTIR + "de" + SIN_PARTIR + "16 · 7" + SIN_PARTIR + "con"
                + SIN_PARTIR + "*");
    }
}

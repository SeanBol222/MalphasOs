package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Cómo {@link ClosingAtBottom#acomodar} baja el cierre de un informe hacia el pie (2026-12-05) sin que se le vaya a
 * otra hoja ni añada una, contra un conversor de mentira que pinta PDF de verdad: el cierre empieza a 500 puntos de
 * arriba, baja con el margen que se le pide —más de lo que dice el margen, como cuando el contenido crece— y al pasar
 * de 700 salta a la hoja siguiente. Ronda completa antes de la versión (2026-12-16): ninguna prueba recorría la
 * búsqueda, solo la medida del borde.
 */
@DisplayName("ClosingAtBottom: bajar el cierre al pie sin cambiar de hoja")
class ClosingAtBottomAcomodarTest {

    private static final ClosingAtBottom.Spec CIERRE = new ClosingAtBottom.Spec("FIRMAS", 690, 750);

    /** Dónde queda la línea base del cierre, en puntos desde arriba, con una bajada en píxeles CSS. */
    private static double baseCon(double bajada) {
        // 1 px son 3/4 de punto; el contenido crece un 20 % más de lo que el margen pide.
        return 500 + bajada * 0.75 * 1.2;
    }

    /**
     * Una conversión: el cierre en la primera hoja mientras su base no pasa de 700; si pasa, en una segunda. Con
     * {@code paginaDeMas}, desde 680 aparece además una segunda hoja con otra cosa, aunque el cierre no se mueva.
     */
    private static byte[] convertir(double bajada, boolean paginaDeMas) {
        double base = baseCon(bajada);
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            PDPage primera = new PDPage(PDRectangle.LETTER);
            documento.addPage(primera);
            escribir(documento, primera, "Contenido del informe", 100);
            if (base <= 700) {
                escribir(documento, primera, "FIRMAS", base);
                if (paginaDeMas && base > 680) {
                    PDPage otra = new PDPage(PDRectangle.LETTER);
                    documento.addPage(otra);
                    escribir(documento, otra, "Una linea que no cupo", 100);
                }
            } else {
                PDPage segunda = new PDPage(PDRectangle.LETTER);
                documento.addPage(segunda);
                escribir(documento, segunda, "FIRMAS", 100);
            }
            documento.save(salida);

            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void escribir(PDDocument documento, PDPage pagina, String texto, double desdeArriba)
            throws IOException {
        try (PDPageContentStream lienzo = new PDPageContentStream(documento, pagina, PDPageContentStream.AppendMode.APPEND,
                false)) {
            lienzo.beginText();
            lienzo.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
            lienzo.newLineAtOffset(72, (float) (792 - desdeArriba));
            lienzo.showText(texto);
            lienzo.endText();
        }
    }

    @Test
    @DisplayName("el primer salto se pasa de hoja: se parte a la mitad y el cierre acaba en la primera, cerca del pie")
    void noCambiaDeHoja() {
        byte[] pdf = ClosingAtBottom.acomodar(bajada -> convertir(bajada, false), CIERRE);

        assertThat(ClosingAtBottom.paginas(pdf)).isEqualTo(1);
        ClosingAtBottom.Posicion donde = ClosingAtBottom.posicion(pdf, CIERRE).orElseThrow();
        assertThat(donde.pagina()).isEqualTo(1);
        assertThat(donde.base()).isGreaterThan(600).isLessThanOrEqualTo(700);
    }

    @Test
    @DisplayName("una bajada que añade una hoja no se acepta aunque el cierre siga en la suya")
    void noAnadeHojas() {
        byte[] pdf = ClosingAtBottom.acomodar(bajada -> convertir(bajada, true), CIERRE);

        assertThat(ClosingAtBottom.paginas(pdf)).isEqualTo(1);
        assertThat(ClosingAtBottom.posicion(pdf, CIERRE).orElseThrow().base()).isLessThanOrEqualTo(680);
    }

    @Test
    @DisplayName("la primera bajada la decide quien convierte, una sola vez, con lo que falta pasado a píxeles")
    void laPrimeraBajada() {
        List<Double> pedidas = new ArrayList<>();

        ClosingAtBottom.acomodar(bajada -> convertir(bajada, false), CIERRE, (pdf, donde, pixeles) -> {
            pedidas.add(pixeles);
            return pixeles / 2;
        });

        double falta = CIERRE.baseObjetivo() - ClosingAtBottom.posicion(convertir(0, false), CIERRE).orElseThrow().base();
        assertThat(pedidas).singleElement()
                .satisfies(px -> assertThat(px).isCloseTo(falta * 4 / 3 - ClosingAtBottom.HOLGURA,
                        org.assertj.core.api.Assertions.within(1e-6)));
    }
}

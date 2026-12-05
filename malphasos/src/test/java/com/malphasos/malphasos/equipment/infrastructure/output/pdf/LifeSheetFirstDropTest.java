package com.malphasos.malphasos.equipment.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.shared.infrastructure.output.pdf.ClosingAtBottom;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Lo que la hoja de vida pide en la primera vuelta (2026-12-05), sobre PDF hechos a mano: la página 1 acaba
 * su historial con una raya a tantos píxeles del límite, y la 2 lleva el cierre, con o sin la cabecera del
 * historial encima.
 */
class LifeSheetFirstDropTest {

    private static final double LO_QUE_FALTA = 725;

    /** El hueco, en píxeles CSS, entre la última raya de la página 1 y el límite del pie. */
    private static byte[] dosPaginas(double huecoEnPixeles, boolean cabeceraEnLaSegunda) throws IOException {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            PDPage primera = new PDPage(PDRectangle.LETTER);
            PDPage segunda = new PDPage(PDRectangle.LETTER);
            documento.addPage(primera);
            documento.addPage(segunda);
            double bordeDesdeArriba = LifeSheetHtmlRenderer.CIERRE.limite() - huecoEnPixeles * 3 / 4;
            try (PDPageContentStream lienzo = new PDPageContentStream(documento, primera)) {
                lienzo.addRect(36, (float) (792 - bordeDesdeArriba), 540, 1);
                lienzo.fill();
            }
            try (PDPageContentStream lienzo = new PDPageContentStream(documento, segunda)) {
                lienzo.beginText();
                lienzo.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                lienzo.newLineAtOffset(36, 600);
                lienzo.showText(cabeceraEnLaSegunda ? LifeSheetHtmlRenderer.CABECERA_DEL_HISTORIAL : "Servicio técnico");
                lienzo.endText();
            }
            documento.save(salida);

            return salida.toByteArray();
        }
    }

    private static double pedido(byte[] pdf, int pagina) {
        return LifeSheetHtmlRenderer.primeraBajada(pdf, new ClosingAtBottom.Posicion(pagina, 188.25), LO_QUE_FALTA);
    }

    @Test
    @DisplayName("con el cierre en la primera página, lo que falta: no hay página de antes")
    void primeraPagina() throws IOException {
        assertThat(pedido(dosPaginas(85, false), 1)).isEqualTo(LO_QUE_FALTA);
    }

    @Test
    @DisplayName("si el historial llega a la página del cierre, lo que falta: bajar es lineal")
    void historialEnLaPaginaDelCierre() throws IOException {
        assertThat(pedido(dosPaginas(85, true), 2)).isEqualTo(LO_QUE_FALTA);
    }

    @Test
    @DisplayName("con hueco para una fila y sobrando bastante, esa fila de más y los márgenes que vuelven")
    void unaFilaYSobra() throws IOException {
        // 85 píxeles: cabe una fila de 44 y sobran 41.
        assertThat(pedido(dosPaginas(85, false), 2)).isCloseTo(
                LO_QUE_FALTA + 44 - LifeSheetHtmlRenderer.LO_QUE_REAPARECE, org.assertj.core.api.Assertions.within(0.01));
    }

    @Test
    @DisplayName("el umbral del hueco: con 24 sobrando, no; con 23, sí")
    void umbral() throws IOException {
        assertThat(pedido(dosPaginas(24, false), 2)).isCloseTo(
                LO_QUE_FALTA - LifeSheetHtmlRenderer.LO_QUE_REAPARECE, org.assertj.core.api.Assertions.within(0.01));
        assertThat(pedido(dosPaginas(23, false), 2)).isCloseTo(LO_QUE_FALTA
                - LifeSheetHtmlRenderer.LO_QUE_REAPARECE - LifeSheetHtmlRenderer.LO_QUE_PASA_SI_NO_HAY_HUECO,
                org.assertj.core.api.Assertions.within(0.01));
    }
}

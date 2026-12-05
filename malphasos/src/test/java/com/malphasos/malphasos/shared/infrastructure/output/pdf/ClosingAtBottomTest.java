package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Lo que {@link ClosingAtBottom} lee de un PDF sin texto (2026-12-05). */
class ClosingAtBottomTest {

    /** Una carta con un recorte a toda la página y, si se pide, una raya pintada que acaba a 700 puntos de arriba. */
    private static byte[] unaPagina(boolean conRaya) throws IOException {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            PDPage pagina = new PDPage(PDRectangle.LETTER);
            documento.addPage(pagina);
            try (PDPageContentStream lienzo = new PDPageContentStream(documento, pagina)) {
                // Como Chromium: un recorte, que no es nada pintado, aquí hasta 742 desde arriba, por encima del límite.
                lienzo.addRect(0, 50, 612, 742);
                lienzo.clip();
                if (conRaya) {
                    // En el PDF se cuenta desde abajo: de 92 a 94 es, desde arriba, de 698 a 700.
                    lienzo.addRect(36, 92, 540, 2);
                    lienzo.fill();
                }
            }
            documento.save(salida);

            return salida.toByteArray();
        }
    }

    @Test
    @DisplayName("el borde más bajo es el de lo pintado, medido desde arriba")
    void bordeDeLoPintado() throws IOException {
        assertThat(ClosingAtBottom.bordeMasBajo(unaPagina(true), 1, 756)).hasValue(700.0);
    }

    @Test
    @DisplayName("un recorte no es nada pintado: sin raya, no hay borde")
    void recorteNoCuenta() throws IOException {
        assertThat(ClosingAtBottom.bordeMasBajo(unaPagina(false), 1, 756)).isEmpty();
    }

    @Test
    @DisplayName("lo que está por debajo del límite —el pie— no cuenta")
    void bajoElLimite() throws IOException {
        assertThat(ClosingAtBottom.bordeMasBajo(unaPagina(true), 1, 650)).isEmpty();
    }

    @Test
    @DisplayName("una página que no existe no tiene borde, y no lanza")
    void paginaQueNoExiste() throws IOException {
        assertThat(ClosingAtBottom.bordeMasBajo(unaPagina(true), 3, 756)).isEmpty();
    }
}

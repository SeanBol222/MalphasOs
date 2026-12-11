package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFStreamEngine;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDType3Font;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/**
 * Lo que trae un PDF por dentro, para las pruebas que convierten con Gotenberg (2026-12-11): las imágenes
 * que se dibujan y las letras con que se escribe. Todo lo que una plantilla carga —la fuente, el logo, las
 * firmas, la foto— va dentro de la página como {@code data:}, que Gotenberg 8.38.1 no filtra con la lista
 * de lo que Chromium puede cargar; si una versión futura lo filtrara y Chromium dejara de cargarlo, el PDF
 * saldría igual, sin ello y sin error: esto es lo que lo ve.
 */
public final class PdfContenido {

    private PdfContenido() {
    }

    /** Un PNG de verdad, de un color y un tamaño: Chromium no dibuja una cabecera PNG sin imagen detrás. */
    public static byte[] png(int ancho, int alto, Color color) {
        BufferedImage imagen = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < ancho; x++) {
            for (int y = 0; y < alto; y++) {
                imagen.setRGB(x, y, color.getRGB());
            }
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            ImageIO.write(imagen, "png", bytes);
        } catch (IOException imposible) {
            throw new UncheckedIOException(imposible);
        }

        return bytes.toByteArray();
    }

    /**
     * El color del centro de cada imagen que se dibuja en la página —{@code #RRGGBB}—, en orden. El color y no
     * el tamaño: Chromium recorta lo que la plantilla encuadra, como la foto, y la vuelve a codificar.
     */
    public static List<String> imagenes(byte[] pdf, int pagina) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            List<String> colores = new ArrayList<>();
            new PDFStreamEngine() {
                @Override
                protected void processOperator(Operator operador, List<COSBase> operandos) throws IOException {
                    if ("Do".equals(operador.getName()) && operandos.getFirst() instanceof COSName nombre) {
                        PDXObject objeto = getResources().getXObject(nombre);
                        if (objeto instanceof PDImageXObject imagen) {
                            BufferedImage pixeles = imagen.getImage();
                            colores.add(String.format("#%06X",
                                    pixeles.getRGB(pixeles.getWidth() / 2, pixeles.getHeight() / 2) & 0xFFFFFF));
                        } else if (objeto instanceof PDFormXObject formulario) {
                            showForm(formulario);
                        }
                        return;
                    }
                    super.processOperator(operador, operandos);
                }
            }.processPage(documento.getPage(pagina - 1));

            return colores;
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    /**
     * Archivo, la letra de la marca, en el PDF: Chromium no la incrusta con su nombre sino como letra de tipo
     * 3, sin nombre, porque es variable —es lo que hace Skia con una variable—. Si no la pudiera cargar,
     * escribiría con la de reserva del contenedor, Liberation Sans, que sí lleva nombre.
     */
    public static final String ARCHIVO = "tipo 3";

    /**
     * Las letras con que se escribe el documento: su nombre, sin el prefijo del subconjunto, o {@link #ARCHIVO}
     * para las de tipo 3. Medido el 2026-12-11, con y sin la lista de lo que Chromium puede cargar: la hoja de
     * vida sale toda en tipo 3, y por eso su prueba exige exactamente {@code {ARCHIVO}}. El informe técnico no
     * puede: las casillas del tipo de servicio, ■ y □ ({@code informe.html}, {@code rs-servicio}), salen con
     * Liberation Sans y Liberation Sans Bold, y el ✓ de los pasos del protocolo ({@code rs-pasos__marca}) con
     * otra de reserva que Chromium también escribe como tipo 3. Ninguno de los tres está en el
     * {@code unicode-range} de los {@code @font-face} de Archivo, así que Chromium los busca en las letras del
     * contenedor; es de antes de la lista y no lo causa ella. Por lo mismo, en el informe «tipo 3» no prueba
     * por sí solo que una letra sea Archivo.
     */
    public static Set<String> fuentes(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            Set<String> nombres = new TreeSet<>();
            PDFTextStripper texto = new PDFTextStripper() {
                @Override
                protected void processTextPosition(TextPosition letra) {
                    nombres.add(letra.getFont() instanceof PDType3Font
                            ? ARCHIVO
                            : String.valueOf(letra.getFont().getName()).replaceFirst("^[A-Z]{6}\\+", ""));
                }
            };
            texto.getText(documento);

            return nombres;
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }
}

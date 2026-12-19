package com.malphasos.malphasos.equipment.certificate;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * Certificados inventados para las pruebas (V77), hechos en la propia prueba con PDFBox: nunca uno real, ni el nombre
 * de un cliente o de un laboratorio de verdad.
 */
public final class PdfDePrueba {

    private PdfDePrueba() {
    }

    /** Un PDF con esas páginas, cada una con un texto que lo hace distinto de los demás. */
    public static byte[] conPaginas(int paginas, String marca) {
        return guardar(documento(paginas, marca), null, null);
    }

    /**
     * Uno con esas páginas que declara otra cantidad en el {@code /Count} de su árbol de páginas: un archivo que miente
     * sobre cuántas tiene.
     */
    public static byte[] conCountFalso(int paginas, int declaradas) {
        PDDocument documento = documento(paginas, "count-falso");
        documento.getPages().getCOSObject().setInt(org.apache.pdfbox.cos.COSName.COUNT, declaradas);
        return guardar(documento, null, null);
    }

    /** Uno que pide contraseña para abrirse. */
    public static byte[] cifradoConContrasena() {
        return guardar(documento(1, "cifrado"), "abrir", "duenio");
    }

    /** Uno que se abre sin contraseña pero lleva restricciones del dueño: también está cifrado. */
    public static byte[] cifradoSinContrasenaDeApertura() {
        return guardar(documento(1, "restringido"), "", "duenio");
    }

    private static PDDocument documento(int paginas, String marca) {
        PDDocument documento = new PDDocument();
        try {
            for (int i = 1; i <= paginas; i++) {
                PDPage pagina = new PDPage();
                documento.addPage(pagina);
                try (PDPageContentStream texto = new PDPageContentStream(documento, pagina)) {
                    texto.beginText();
                    texto.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    texto.newLineAtOffset(72, 720);
                    texto.showText("Certificado de ejemplo " + marca + " - pagina " + i);
                    texto.endText();
                }
            }
            return documento;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] guardar(PDDocument documento, String usuario, String duenio) {
        try (documento; ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            if (duenio != null) {
                StandardProtectionPolicy politica = new StandardProtectionPolicy(duenio, usuario, new AccessPermission());
                politica.setEncryptionKeyLength(128);
                documento.protect(politica);
            }
            documento.save(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

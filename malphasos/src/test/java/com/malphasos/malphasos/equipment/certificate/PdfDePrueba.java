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

    /**
     * Una bomba de descompresión (QA, V77): un catálogo normal y las páginas en un {@code /ObjStm} cuyo contenido
     * empieza con {@code inflado} bytes de relleno. Pocos megas que se inflan a lo que se pida.
     */
    public static byte[] bombaDeDescompresion(long inflado) {
        try {
            String paginas = "<< /Type /Pages /Kids [5 0 R] /Count 1 >>\n";
            String pagina = "<< /Type /Page /Parent 4 0 R /MediaBox [0 0 612 792] >>\n";
            String cabecera = "4 " + inflado + " 5 " + (inflado + paginas.length()) + " ";
            java.io.ByteArrayOutputStream comprimido = new java.io.ByteArrayOutputStream();
            try (var z = new java.util.zip.DeflaterOutputStream(comprimido, new java.util.zip.Deflater(9), 1 << 16)) {
                z.write(cabecera.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                byte[] blancos = new byte[1 << 20];
                java.util.Arrays.fill(blancos, (byte) ' ');
                for (long escrito = 0; escrito < inflado; escrito += blancos.length) {
                    z.write(blancos, 0, (int) Math.min(blancos.length, inflado - escrito));
                }
                z.write((paginas + pagina).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            }
            byte[] flujo = comprimido.toByteArray();

            java.io.ByteArrayOutputStream pdf = new java.io.ByteArrayOutputStream();
            pdf.write("%PDF-1.7\n%\u00e2\u00e3\n".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
            long uno = pdf.size();
            pdf.write("1 0 obj\n<< /Type /Catalog /Pages 4 0 R >>\nendobj\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            long dos = pdf.size();
            pdf.write(("2 0 obj\n<< /Type /ObjStm /N 2 /First " + cabecera.length() + " /Filter /FlateDecode /Length "
                    + flujo.length + " >>\nstream\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            pdf.write(flujo);
            pdf.write("\nendstream\nendobj\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            long tres = pdf.size();
            java.io.ByteArrayOutputStream filas = new java.io.ByteArrayOutputStream();
            fila(filas, 0, 0, 65535);
            fila(filas, 1, uno, 0);
            fila(filas, 1, dos, 0);
            fila(filas, 1, tres, 0);
            fila(filas, 2, 2, 0);
            fila(filas, 2, 2, 1);
            pdf.write(("3 0 obj\n<< /Type /XRef /Size 6 /W [1 4 2] /Root 1 0 R /Length " + filas.size()
                    + " >>\nstream\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            pdf.write(filas.toByteArray());
            pdf.write(("\nendstream\nendobj\nstartxref\n" + tres + "\n%%EOF\n")
                    .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            return pdf.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void fila(java.io.ByteArrayOutputStream filas, int tipo, long campo2, int campo3) {
        filas.write(tipo);
        for (int corrimiento = 24; corrimiento >= 0; corrimiento -= 8) {
            filas.write((int) (campo2 >>> corrimiento) & 0xff);
        }
        filas.write((campo3 >>> 8) & 0xff);
        filas.write(campo3 & 0xff);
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

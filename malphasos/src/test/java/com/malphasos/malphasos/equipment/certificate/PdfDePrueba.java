package com.malphasos.malphasos.equipment.certificate;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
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

    /**
     * Un catálogo normal y sus páginas en un flujo de objetos cuyo contenido empieza con {@code relleno} bytes en
     * blanco: con mucho relleno es una bomba de descompresión; con poco, un PDF honrado (QA, V77). {@code forma} dice
     * cómo se escribe el flujo de objetos:
     *
     * <ul>
     *   <li>«normal» ({@code /FlateDecode}), «abreviado» ({@code [/Fl]}), «hex» ({@code [/ASCIIHexDecode
     *       /FlateDecode]}) o «diccionarioLargo» (el {@code /Type} y el {@code /Filter} a más de 4 KB de
     *       {@code stream});
     *   <li>«sinTipo» (sin {@code /Type}), «tipoRef» ({@code /Type 8 0 R}), «endobjPegado» ({@code endobj2 0 obj})
     *       o «comentarioAntesDeObj» ({@code 2 0 %qa⏎obj});
     *   <li>«sinReferencias» (normal, sin flujo de referencias ni {@code startxref}: PDFBox lo repara) y
     *       «sinReferenciasNiTipo» (sin referencias, y el flujo solo lleva {@code /QaMarca /ObjStm}, sin {@code /Type}
     *       ni {@code /N}: la reparación de PDFBox lo encuentra por esas letras y lo infla entero);
     *   <li>«cifrado» (normal, con restricciones del dueño y sin contraseña de apertura: el flujo de objetos va
     *       cifrado con RC4 de 40 bits, el manejador estándar de la revisión 2, de modo que solo se ve la bomba
     *       después de descifrarlo).
     * </ul>
     */
    public static byte[] conFlujoDeObjetos(long relleno, String forma) {
        try {
            String paginas = "<< /Type /Pages /Kids [5 0 R] /Count 1 >>\n";
            String pagina = "<< /Type /Page /Parent 4 0 R /MediaBox [0 0 612 792] >>\n";
            String indice = "4 " + relleno + " 5 " + (relleno + paginas.length()) + " ";
            ByteArrayOutputStream comprimido = new ByteArrayOutputStream();
            try (DeflaterOutputStream z = new DeflaterOutputStream(comprimido, new Deflater(9), 1 << 16)) {
                z.write(indice.getBytes(StandardCharsets.US_ASCII));
                byte[] blancos = new byte[1 << 20];
                Arrays.fill(blancos, (byte) ' ');
                for (long escrito = 0; escrito < relleno; escrito += blancos.length) {
                    z.write(blancos, 0, (int) Math.min(blancos.length, relleno - escrito));
                }
                z.write((paginas + pagina).getBytes(StandardCharsets.US_ASCII));
            }
            byte[] datos = comprimido.toByteArray();
            String filtro = "/Filter /FlateDecode";
            String largo = "";
            switch (forma) {
                case "abreviado" -> filtro = "/Filter [/Fl]";
                case "hex" -> {
                    filtro = "/Filter [/ASCIIHexDecode /FlateDecode]";
                    datos = (HexFormat.of().formatHex(datos) + ">").getBytes(StandardCharsets.US_ASCII);
                }
                case "diccionarioLargo" -> largo = " /QaRelleno (" + "x".repeat(5000) + ")";
                default -> { }
            }
            String tipo = switch (forma) {
                case "sinTipo" -> "/N 2 /First " + indice.length() + " ";
                case "tipoRef" -> "/Type 8 0 R /N 2 /First " + indice.length() + " ";
                case "sinReferenciasNiTipo" -> "/QaMarca /ObjStm ";
                default -> "/Type /ObjStm /N 2 /First " + indice.length() + " ";
            };
            String cabecera = switch (forma) {
                case "endobjPegado" -> "2 0 obj";
                case "comentarioAntesDeObj" -> "2 0 %qa\nobj\n";
                default -> "2 0 obj\n";
            };
            boolean sinReferencias = forma.startsWith("sinReferencias");
            boolean cifrado = forma.equals("cifrado");
            Cifrado clave = cifrado ? new Cifrado() : null;
            if (cifrado) {
                datos = clave.rc4(2, datos);
            }

            ByteArrayOutputStream pdf = new ByteArrayOutputStream();
            pdf.write("%PDF-1.7\n%\u00e2\u00e3\n".getBytes(StandardCharsets.ISO_8859_1));
            long uno = pdf.size();
            String finDelCatalogo = forma.equals("endobjPegado") ? "" : "\n";
            pdf.write(("1 0 obj\n<< /Type /Catalog /Pages 4 0 R >>\nendobj" + finDelCatalogo)
                    .getBytes(StandardCharsets.US_ASCII));
            long dos = pdf.size();
            pdf.write((cabecera + "<< " + tipo + filtro + largo + " /Length " + datos.length + " >>\nstream\n")
                    .getBytes(StandardCharsets.US_ASCII));
            pdf.write(datos);
            pdf.write("\nendstream\nendobj\n".getBytes(StandardCharsets.US_ASCII));
            if (forma.equals("tipoRef")) {
                pdf.write("8 0 obj\n/ObjStm\nendobj\n".getBytes(StandardCharsets.US_ASCII));
            }
            if (sinReferencias) {
                pdf.write("%%EOF\n".getBytes(StandardCharsets.US_ASCII));
                return pdf.toByteArray();
            }
            long seis = pdf.size();
            if (cifrado) {
                pdf.write(("6 0 obj\n" + clave.diccionario() + "\nendobj\n").getBytes(StandardCharsets.US_ASCII));
            }
            long tres = pdf.size();
            ByteArrayOutputStream filas = new ByteArrayOutputStream();
            filaDeReferencias(filas, 0, 0, 65535);
            filaDeReferencias(filas, 1, uno, 0);
            filaDeReferencias(filas, 1, dos, 0);
            filaDeReferencias(filas, 1, tres, 0);
            filaDeReferencias(filas, 2, 2, 0);
            filaDeReferencias(filas, 2, 2, 1);
            if (cifrado) {
                filaDeReferencias(filas, 1, seis, 0);
            }
            String delCifrado = cifrado ? " /Encrypt 6 0 R /ID [<" + clave.idHex() + "><" + clave.idHex() + ">]" : "";
            pdf.write(("3 0 obj\n<< /Type /XRef /Size " + (cifrado ? 7 : 6) + " /W [1 4 2] /Root 1 0 R" + delCifrado
                    + " /Length " + filas.size() + " >>\nstream\n").getBytes(StandardCharsets.US_ASCII));
            pdf.write(filas.toByteArray());
            pdf.write(("\nendstream\nendobj\nstartxref\n" + tres + "\n%%EOF\n").getBytes(StandardCharsets.US_ASCII));
            return pdf.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * El manejador de seguridad estándar, revisión 2 (RC4 de 40 bits), sin contraseña de apertura y con una del dueño
     * inventada: lo justo para cifrar a mano un flujo de objetos. Algoritmos 1 a 4 de ISO 32000-1, 7.6.3.
     */
    private static final class Cifrado {
        private static final byte[] RELLENO = HexFormat.of().parseHex(
                "28BF4E5E4E758A4164004E56FFFA01082E2E00B6D0683E802F0CA9FE6453697A");
        private static final int PERMISOS = -44;

        private final byte[] id = "IdDePruebaInvent".getBytes(StandardCharsets.US_ASCII);
        private final byte[] propietario;
        private final byte[] usuario;
        private final byte[] clave;

        Cifrado() throws IOException {
            byte[] delDueno = Arrays.copyOf(md5(rellenar("dueno-inventado")), 5);
            propietario = rc4Con(delDueno, RELLENO);
            ByteArrayOutputStream semilla = new ByteArrayOutputStream();
            semilla.write(RELLENO);
            semilla.write(propietario);
            semilla.write(new byte[] {(byte) PERMISOS, (byte) (PERMISOS >> 8), (byte) (PERMISOS >> 16),
                    (byte) (PERMISOS >> 24)});
            semilla.write(id);
            clave = Arrays.copyOf(md5(semilla.toByteArray()), 5);
            usuario = rc4Con(clave, RELLENO);
        }

        String diccionario() {
            return "<< /Filter /Standard /V 1 /R 2 /O <" + HexFormat.of().formatHex(propietario) + "> /U <"
                    + HexFormat.of().formatHex(usuario) + "> /P " + PERMISOS + " >>";
        }

        String idHex() {
            return HexFormat.of().formatHex(id);
        }

        byte[] rc4(int numero, byte[] datos) {
            byte[] semilla = Arrays.copyOf(clave, clave.length + 5);
            semilla[5] = (byte) numero;
            semilla[6] = (byte) (numero >> 8);
            semilla[7] = (byte) (numero >> 16);
            return rc4Con(Arrays.copyOf(md5(semilla), 10), datos);
        }

        private static byte[] rellenar(String contrasena) {
            byte[] propia = contrasena.getBytes(StandardCharsets.ISO_8859_1);
            byte[] rellena = Arrays.copyOf(propia, 32);
            System.arraycopy(RELLENO, 0, rellena, propia.length, 32 - propia.length);
            return rellena;
        }

        private static byte[] md5(byte[] datos) {
            try {
                return MessageDigest.getInstance("MD5").digest(datos);
            } catch (GeneralSecurityException sinMd5) {
                throw new IllegalStateException(sinMd5);
            }
        }

        private static byte[] rc4Con(byte[] clave, byte[] datos) {
            try {
                Cipher rc4 = Cipher.getInstance("ARCFOUR");
                rc4.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(clave, "ARCFOUR"));
                return rc4.doFinal(datos);
            } catch (GeneralSecurityException sinRc4) {
                throw new IllegalStateException(sinRc4);
            }
        }
    }

    private static void filaDeReferencias(ByteArrayOutputStream filas, int tipo, long campo2, int campo3) {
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

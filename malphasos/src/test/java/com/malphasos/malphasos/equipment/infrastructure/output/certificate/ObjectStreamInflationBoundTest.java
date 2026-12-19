package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * La medida de los flujos de objetos y de referencias antes de abrir un PDF (V77, QA): encuentra los diccionarios
 * enteros, sea cual sea su largo, y decodifica por la cadena de filtros que declaran, como se escriba. PDF inventados.
 */
class ObjectStreamInflationBoundTest {

    private static final long MB = 1024L * 1024;

    private static byte[] deflate(byte[] datos) {
        ByteArrayOutputStream comprimido = new ByteArrayOutputStream();
        try (DeflaterOutputStream z = new DeflaterOutputStream(comprimido, new Deflater(9))) {
            z.write(datos);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return comprimido.toByteArray();
    }

    private static byte[] rellenoComprimido(String cabecera, long relleno, String cola) {
        ByteArrayOutputStream comprimido = new ByteArrayOutputStream();
        try (DeflaterOutputStream z = new DeflaterOutputStream(comprimido, new Deflater(9), 1 << 16)) {
            z.write(cabecera.getBytes(StandardCharsets.US_ASCII));
            byte[] blancos = new byte[1 << 20];
            Arrays.fill(blancos, (byte) ' ');
            for (long escrito = 0; escrito < relleno; escrito += blancos.length) {
                z.write(blancos, 0, (int) Math.min(blancos.length, relleno - escrito));
            }
            z.write(cola.getBytes(StandardCharsets.US_ASCII));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return comprimido.toByteArray();
    }

    /**
     * Un PDF con las páginas en un flujo de objetos. {@code filtro}: lo que va tras {@code /Filter} en el flujo de
     * objetos; {@code hex}: si sus datos van además en hexadecimal; {@code largo}: un diccionario de más de 4 KB;
     * {@code filtroXref}: el de las referencias, que va comprimido si no es nulo.
     */
    static byte[] pdf(long relleno, String filtro, boolean hex, boolean largo, String filtroXref) {
        try {
            String paginas = "<< /Type /Pages /Kids [5 0 R] /Count 1 >>\n";
            String pagina = "<< /Type /Page /Parent 4 0 R /MediaBox [0 0 612 792] >>\n";
            String cabecera = "4 " + relleno + " 5 " + (relleno + paginas.length()) + " ";
            byte[] flujo = rellenoComprimido(cabecera, relleno, paginas + pagina);
            if (hex) {
                flujo = (HexFormat.of().formatHex(flujo) + ">").getBytes(StandardCharsets.US_ASCII);
            }
            String extra = largo ? " /Relleno (" + "x".repeat(6000) + ")" : "";

            ByteArrayOutputStream pdf = new ByteArrayOutputStream();
            pdf.write("%PDF-1.7\n%\u00e2\u00e3\n".getBytes(StandardCharsets.ISO_8859_1));
            long uno = pdf.size();
            pdf.write("1 0 obj\n<< /Type /Catalog /Pages 4 0 R >>\nendobj\n".getBytes(StandardCharsets.US_ASCII));
            long dos = pdf.size();
            pdf.write(("2 0 obj\n<< /Type /ObjStm /N 2 /First " + cabecera.length() + " /Filter " + filtro + extra
                    + " /Length " + flujo.length + " >>\nstream\n").getBytes(StandardCharsets.US_ASCII));
            pdf.write(flujo);
            pdf.write("\nendstream\nendobj\n".getBytes(StandardCharsets.US_ASCII));
            long tres = pdf.size();
            ByteArrayOutputStream filas = new ByteArrayOutputStream();
            fila(filas, 0, 0, 65535);
            fila(filas, 1, uno, 0);
            fila(filas, 1, dos, 0);
            fila(filas, 1, tres, 0);
            fila(filas, 2, 2, 0);
            fila(filas, 2, 2, 1);
            byte[] referencias = filtroXref == null ? filas.toByteArray() : deflate(filas.toByteArray());
            pdf.write(("3 0 obj\n<< /Type /XRef /Size 6 /W [1 4 2] /Root 1 0 R"
                    + (filtroXref == null ? "" : " /Filter " + filtroXref) + " /Length " + referencias.length
                    + " >>\nstream\n").getBytes(StandardCharsets.US_ASCII));
            pdf.write(referencias);
            pdf.write(("\nendstream\nendobj\nstartxref\n" + tres + "\n%%EOF\n").getBytes(StandardCharsets.US_ASCII));
            return pdf.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void fila(ByteArrayOutputStream filas, int tipo, long campo2, int campo3) {
        filas.write(tipo);
        for (int corrimiento = 24; corrimiento >= 0; corrimiento -= 8) {
            filas.write((int) (campo2 >>> corrimiento) & 0xff);
        }
        filas.write((campo3 >>> 8) & 0xff);
        filas.write(campo3 & 0xff);
    }

    private static void seRechaza(byte[] pdf) {
        long inicio = System.nanoTime();
        assertThatThrownBy(() -> ObjectStreamInflationBound.medir(pdf, ObjectStreamInflationBound.MAXIMO_INFLADO))
                .isInstanceOf(ObjectStreamInflationBound.NoSeAbre.class);
        assertThat((System.nanoTime() - inicio) / 1_000_000L).isLessThan(5_000);
    }

    private static void seAcepta(byte[] pdf) throws Exception {
        ObjectStreamInflationBound.medir(pdf, ObjectStreamInflationBound.MAXIMO_INFLADO);
    }

    @Nested
    class LasBombas {

        @Test
        @DisplayName("con /Filter /FlateDecode")
        void flate() {
            seRechaza(pdf(512 * MB, "/FlateDecode", false, false, null));
        }

        @Test
        @DisplayName("con la abreviatura en una lista, [/Fl]")
        void abreviadaEnLista() {
            seRechaza(pdf(512 * MB, "[/Fl]", false, false, null));
        }

        @Test
        @DisplayName("con una cadena de filtros, [/ASCIIHexDecode /FlateDecode] y [/AHx /Fl]")
        void cadena() {
            seRechaza(pdf(512 * MB, "[/ASCIIHexDecode /FlateDecode]", true, false, null));
            seRechaza(pdf(512 * MB, "[/AHx /Fl]", true, false, null));
        }

        @Test
        @DisplayName("con el /Type y el /Filter a más de 4 KB de «stream»")
        void diccionarioLargo() {
            seRechaza(pdf(512 * MB, "/FlateDecode", false, true, null));
        }

        @Test
        @DisplayName("con el nombre escrito con escapes, /Fl#61teDecode")
        void nombreConEscape() {
            seRechaza(pdf(512 * MB, "/Fl#61teDecode", false, false, null));
        }
    }

    /** Un PDF hecho a mano: los objetos tal cual, y al final {@code startxref} con ese desplazamiento si no es nulo. */
    private static byte[] aMano(Object... partes) {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        pdf.writeBytes("%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII));
        for (Object parte : partes) {
            pdf.writeBytes(parte instanceof byte[] bytes ? bytes
                    : parte.toString().getBytes(StandardCharsets.ISO_8859_1));
        }
        return pdf.toByteArray();
    }

    @Nested
    class ComoLoLeePdfBox {

        @Test
        @DisplayName("un flujo de objetos sin /Type se reconoce por /N y /First")
        void sinTipo() {
            seRechaza(PdfDePrueba.conFlujoDeObjetos(512 * MB, "sinTipo"));
        }

        @Test
        @DisplayName("un /Type por referencia a un objeto simple, /Type 8 0 R, se resuelve")
        void tipoPorReferencia() {
            seRechaza(PdfDePrueba.conFlujoDeObjetos(512 * MB, "tipoRef"));
        }

        @Test
        @DisplayName("una cabecera pegada al endobj anterior, endobj2 0 obj, se ve")
        void endobjPegado() {
            seRechaza(PdfDePrueba.conFlujoDeObjetos(512 * MB, "endobjPegado"));
        }

        @Test
        @DisplayName("una cabecera con un comentario antes de obj, 2 0 %x⏎obj, se ve")
        void comentarioEnLaCabecera() {
            seRechaza(PdfDePrueba.conFlujoDeObjetos(512 * MB, "comentarioAntesDeObj"));
        }

        @Test
        @DisplayName("sin tabla de referencias, lo que la reparación encuentra por las letras /ObjStm se mide")
        void lasLetrasDeLaReparacion() {
            seRechaza(PdfDePrueba.conFlujoDeObjetos(512 * MB, "sinReferenciasNiTipo"));
        }

        @Test
        @DisplayName("el flujo al que apunta startxref se mide aunque no diga que es de referencias")
        void elDeStartxref() {
            byte[] datos = rellenoComprimido("", 512 * MB, "");
            String cabecera = "1 0 obj\n<< /Filter /FlateDecode /Length " + datos.length + " >>\nstream\n";
            seRechaza(aMano(cabecera, datos, "\nendstream\nendobj\nstartxref\n9\n%%EOF\n"));
        }

        @Test
        @DisplayName("un /Length por referencia se respeta aunque los datos lleven un endstream falso dentro")
        void largoPorReferencia() throws IOException {
            ByteArrayOutputStream comprimido = new ByteArrayOutputStream();
            Deflater deflater = new Deflater(Deflater.NO_COMPRESSION);
            try (DeflaterOutputStream z = new DeflaterOutputStream(comprimido, deflater, 1 << 16, true)) {
                z.write("\nendstream\nendobj\n".getBytes(StandardCharsets.US_ASCII));
                z.flush();
                deflater.setLevel(Deflater.BEST_COMPRESSION);
                byte[] blancos = new byte[1 << 20];
                Arrays.fill(blancos, (byte) ' ');
                for (int vuelta = 0; vuelta < 512; vuelta++) {
                    z.write(blancos);
                }
            }
            byte[] datos = comprimido.toByteArray();
            seRechaza(aMano("1 0 obj\n<< /Type /ObjStm /N 1 /First 4 /Filter /FlateDecode /Length 9 0 R >>\nstream\n",
                    datos, "\nendstream\nendobj\n9 0 obj\n" + datos.length + "\nendobj\n%%EOF\n"));
        }

        @Test
        @DisplayName("un archivo hecho para que recorrerlo cueste el cuadrado de su tamaño no se abre, y no tarda")
        void sinTrabajoCuadratico() {
            seRechaza(aMano(" 1 0 obj (".repeat(400_000)));
        }
    }

    @Nested
    class LoQueNoSeMide {

        @Test
        @DisplayName("un flujo de objetos con un filtro que no se sabe decodificar no se abre")
        void filtroDesconocido() {
            seRechaza(pdf(MB, "/DCTDecode", false, false, null));
        }

        @Test
        @DisplayName("un flujo de objetos cuyos datos no son lo que dice su filtro no se abre")
        void datosQueNoSonFlate() {
            seRechaza(pdf(MB, "/FlateDecode", true, false, null));
        }

        @Test
        @DisplayName("un diccionario de flujo que no se deja leer no se abre")
        void diccionarioRoto() {
            byte[] roto = "%PDF-1.7\n2 0 obj\n<< /Type /ObjStm /N 2 ) >>\nstream\nxxx\nendstream\nendobj\n"
                    .getBytes(StandardCharsets.US_ASCII);
            seRechaza(roto);
        }
    }

    @Nested
    class LosHonrados {

        @Test
        @DisplayName("un flujo de objetos de 1 MB, comprimido, entra")
        void unMega() throws Exception {
            seAcepta(pdf(MB, "/FlateDecode", false, false, null));
        }

        @Test
        @DisplayName("uno con el diccionario del flujo de objetos largo entra")
        void diccionarioLargo() throws Exception {
            seAcepta(pdf(MB, "/FlateDecode", false, true, null));
        }

        @Test
        @DisplayName("uno con el flujo de referencias comprimido y su filtro en una lista entra")
        void referenciasEnLista() throws Exception {
            seAcepta(pdf(MB, "[/FlateDecode]", false, false, "[/FlateDecode]"));
        }

        @Test
        @DisplayName("uno con la cadena hexadecimal y Flate, bajo el tope, entra")
        void cadenaHonrada() throws Exception {
            seAcepta(pdf(MB, "[/AHx /Fl]", true, false, "/Fl"));
        }

        @Test
        @DisplayName("los PDF que guarda PDFBox, con flujos de objetos, entran")
        void deLibreria() throws Exception {
            seAcepta(PdfDePrueba.conPaginas(30, "honrado"));
        }

        @Test
        @DisplayName("las formas que PDFBox lee igual, sin bomba, entran: también un flujo de objetos sin /Type")
        void escritosDeOtraManera() throws Exception {
            for (String forma : List.of("sinTipo", "tipoRef", "endobjPegado", "comentarioAntesDeObj",
                    "sinReferencias")) {
                seAcepta(PdfDePrueba.conFlujoDeObjetos(1024, forma));
            }
        }

        @Test
        @DisplayName("uno con restricciones del dueño entra: sus flujos de objetos, cifrados, se miden después")
        void cifrado() throws Exception {
            seAcepta(PdfDePrueba.cifradoSinContrasenaDeApertura());
        }
    }

    @Nested
    class LosFiltros {

        private static long contar(byte[] datos, String... filtros) throws IOException {
            return PdfStreamFilters.contar(new ByteArrayInputStream(datos), List.of(filtros), Long.MAX_VALUE);
        }

        @Test
        @DisplayName("ASCIIHexDecode: pares, blancos y una cifra suelta al final")
        void hexadecimal() throws IOException {
            assertThat(contar("48 6f6C\n61>".getBytes(StandardCharsets.US_ASCII), "AHx")).isEqualTo(4);
            assertThat(contar("486>".getBytes(StandardCharsets.US_ASCII), "ASCIIHexDecode")).isEqualTo(2);
        }

        @Test
        @DisplayName("ASCII85Decode: «Hola, patron de ejemplo» son 23 bytes, y z son cuatro ceros")
        void ascii85() throws IOException {
            assertThat(contar("88i<Q/0Jn?FE2;;+Co%+ASPdnE,9F~>".getBytes(StandardCharsets.US_ASCII), "A85"))
                    .isEqualTo(23);
            assertThat(contar("zz~>".getBytes(StandardCharsets.US_ASCII), "ASCII85Decode")).isEqualTo(8);
        }

        @Test
        @DisplayName("RunLengthDecode: una copia y una repetición")
        void runLength() throws IOException {
            assertThat(contar(new byte[] {2, 'a', 'b', 'c', (byte) 254, 'z', (byte) 128}, "RL")).isEqualTo(6);
        }

        @Test
        @DisplayName("LZWDecode: el ejemplo de la norma, «-----A---B»")
        void lzw() throws IOException {
            byte[] codificado = {(byte) 0x80, 0x0B, 0x60, 0x50, 0x22, 0x0C, 0x0C, (byte) 0x85, 0x01};
            assertThat(contar(codificado, "LZW")).isEqualTo(10);
        }

        @Test
        @DisplayName("una cadena se aplica en orden, y se deja de leer pasado el tope")
        void ordenYTope() throws IOException {
            byte[] hexDeFlate = (HexFormat.of().formatHex(deflate(new byte[10_000])) + ">")
                    .getBytes(StandardCharsets.US_ASCII);
            assertThat(contar(hexDeFlate, "ASCIIHexDecode", "FlateDecode")).isEqualTo(10_000);
            assertThat(PdfStreamFilters.contar(new ByteArrayInputStream(hexDeFlate),
                    List.of("AHx", "Fl"), 100)).isEqualTo(101);
        }
    }
}

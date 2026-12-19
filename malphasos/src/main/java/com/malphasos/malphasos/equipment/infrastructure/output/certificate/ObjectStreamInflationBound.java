package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import java.nio.charset.StandardCharsets;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Antes de abrir un PDF con PDFBox, mide cuánto se inflan sus flujos de objetos y de referencias ({@code /ObjStm} y
 * {@code /XRef} con {@code /FlateDecode}), sin guardar lo inflado: una bomba de descompresión —unos megas que se
 * inflan a gigas justo donde viven las páginas— se rechaza en un segundo, tenga el servidor la memoria que tenga
 * (V77). PDFBox infla esos flujos enteros en memoria para contar las páginas y no respeta un tope para ellos.
 *
 * <p>Solo esos flujos, porque son los que PDFBox infla para abrir el documento y contar sus páginas; las imágenes de
 * un certificado escaneado no se inflan aquí. Un flujo que no se deja inflar —cifrado, o un falso positivo al buscar
 * la palabra {@code stream}— no se mide: para lo que escape a esta medida queda el rechazo por memoria del inspector.
 */
final class ObjectStreamInflationBound {

    /** Mucho más de lo que suman los flujos de objetos de un certificado de 30 páginas, y lejos de la memoria. */
    static final long MAXIMO_INFLADO = 64L * 1024 * 1024;

    private static final byte[] STREAM = "stream".getBytes(StandardCharsets.US_ASCII);
    private static final int DICCIONARIO_MAXIMO = 4096;

    private ObjectStreamInflationBound() {
    }

    /** Si los flujos de objetos y de referencias, inflados, pasan del tope. */
    static boolean excede(byte[] pdf, long maximo) {
        long total = 0;
        for (int i = indice(pdf, STREAM, 0); i >= 0; i = indice(pdf, STREAM, i + STREAM.length)) {
            int datos = inicioDeLosDatos(pdf, i + STREAM.length);
            if (datos < 0 || !esFlujoDeObjetosComprimido(pdf, i)) {
                continue;
            }
            total += inflado(pdf, datos, maximo - total + 1);
            if (total > maximo) {
                return true;
            }
        }

        return false;
    }

    /** La palabra {@code stream} va seguida de un fin de línea, y lo que sigue son los datos. */
    private static int inicioDeLosDatos(byte[] pdf, int despues) {
        if (despues < pdf.length && pdf[despues] == '\n') {
            return despues + 1;
        }
        if (despues + 1 < pdf.length && pdf[despues] == '\r' && pdf[despues + 1] == '\n') {
            return despues + 2;
        }

        return -1;
    }

    /** El diccionario que precede a {@code stream}: termina en {@code >>} y dice si es un flujo de objetos comprimido. */
    private static boolean esFlujoDeObjetosComprimido(byte[] pdf, int stream) {
        int fin = stream - 1;
        while (fin >= 0 && Character.isWhitespace(pdf[fin])) {
            fin--;
        }
        if (fin < 1 || pdf[fin] != '>' || pdf[fin - 1] != '>') {
            return false;
        }

        int inicio = Math.max(0, fin - DICCIONARIO_MAXIMO);
        String diccionario = new String(pdf, inicio, fin - inicio + 1, StandardCharsets.ISO_8859_1);
        int obj = diccionario.lastIndexOf("obj");
        String suyo = obj >= 0 ? diccionario.substring(obj) : diccionario;

        return (suyo.contains("/ObjStm") || suyo.contains("/XRef"))
                && (suyo.contains("/FlateDecode") || suyo.contains("/Fl "));
    }

    /** Cuánto se infla, sin guardarlo y sin pasar de {@code hasta}; lo que no se deja inflar cuenta lo que llegó. */
    private static long inflado(byte[] pdf, int datos, long hasta) {
        Inflater inflador = new Inflater();
        try {
            inflador.setInput(pdf, datos, pdf.length - datos);
            byte[] descarte = new byte[64 * 1024];
            long total = 0;
            while (!inflador.finished() && total < hasta) {
                int n = inflador.inflate(descarte);
                if (n == 0 && (inflador.needsInput() || inflador.needsDictionary())) {
                    break;
                }
                total += n;
            }
            return total;
        } catch (DataFormatException noSeDejaInflar) {
            return 0;
        } finally {
            inflador.end();
        }
    }

    private static int indice(byte[] datos, byte[] buscado, int desde) {
        outer:
        for (int i = desde; i <= datos.length - buscado.length; i++) {
            for (int j = 0; j < buscado.length; j++) {
                if (datos[i + j] != buscado[j]) {
                    continue outer;
                }
            }
            // «endstream» también contiene «stream»: solo cuenta el que abre los datos.
            if (i >= 3 && datos[i - 3] == 'e' && datos[i - 2] == 'n' && datos[i - 1] == 'd') {
                continue;
            }
            return i;
        }
        return -1;
    }
}

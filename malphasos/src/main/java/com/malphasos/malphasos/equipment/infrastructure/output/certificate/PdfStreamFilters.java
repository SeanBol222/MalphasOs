package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.zip.InflaterInputStream;

/**
 * Decodifica un flujo de un PDF por su cadena de filtros, en orden, para <b>contar</b> cuánto sale sin guardarlo (V77):
 * es lo que permite medir una bomba de descompresión antes de que PDFBox la infle en memoria. Cada filtro es un
 * {@link InputStream} que lee del anterior, así que nada se acumula. Se entienden los filtros que pueden llevar un flujo
 * de objetos o de referencias, con su nombre completo o abreviado; cualquier otro no se sabe medir y se dice.
 *
 * <p>Los {@code /DecodeParms} no se miran: los predictores solo pueden achicar lo que sale, de modo que lo contado sin
 * ellos es una cota por arriba.
 */
final class PdfStreamFilters {

    /** Un filtro que no se sabe decodificar: el flujo no se puede medir. */
    static final class FiltroDesconocido extends IOException {
        FiltroDesconocido(String filtro) {
            super("Filtro que no se sabe medir: " + filtro);
        }
    }

    private PdfStreamFilters() {
    }

    /**
     * Cuántos bytes salen de decodificar {@code crudo} por esos filtros, sin pasar de {@code tope}: si lo pasa, devuelve
     * {@code tope + 1} y deja de leer.
     *
     * @param filtros los nombres, sin la barra, en el orden en que se aplican
     * @throws FiltroDesconocido si alguno no se sabe decodificar
     * @throws IOException si los datos no se dejan decodificar por lo que dicen ser
     */
    static long contar(InputStream crudo, List<String> filtros, long tope) throws IOException {
        InputStream salida = crudo;
        for (String filtro : filtros) {
            salida = decodificador(salida, filtro);
        }

        byte[] descarte = new byte[64 * 1024];
        long total = 0;
        try {
            int leidos;
            while ((leidos = salida.read(descarte)) > 0) {
                total += leidos;
                if (total > tope) {
                    return tope + 1;
                }
            }
        } catch (EOFException finDeFlate) {
            // Un flujo de Flate sin su cierre: cuenta lo que llegó, como PDFBox, que también lo tolera.
        }

        return total;
    }

    private static InputStream decodificador(InputStream entrada, String filtro) throws FiltroDesconocido {
        return switch (filtro) {
            case "FlateDecode", "Fl" -> new InflaterInputStream(entrada);
            case "ASCIIHexDecode", "AHx" -> new AsciiHex(entrada);
            case "ASCII85Decode", "A85" -> new Ascii85(entrada);
            case "LZWDecode", "LZW" -> new Lzw(entrada);
            case "RunLengthDecode", "RL" -> new RunLength(entrada);
            default -> throw new FiltroDesconocido(filtro);
        };
    }

    /** La base: los decodificadores producen de a bloques en un búfer y lo entregan. */
    private abstract static class PorBloques extends InputStream {
        protected final InputStream entrada;
        private final ByteArrayOutputStream bloque = new ByteArrayOutputStream();
        private byte[] listo = new byte[0];
        private int posicion;
        private boolean terminado;

        PorBloques(InputStream entrada) {
            this.entrada = entrada;
        }

        /** Escribe en {@code salida} lo siguiente; falso si ya no hay más. */
        protected abstract boolean producir(ByteArrayOutputStream salida) throws IOException;

        @Override
        public int read() throws IOException {
            byte[] uno = new byte[1];
            int n = read(uno, 0, 1);
            return n <= 0 ? -1 : uno[0] & 0xff;
        }

        @Override
        public int read(byte[] destino, int desde, int cuantos) throws IOException {
            while (posicion >= listo.length) {
                if (terminado) {
                    return -1;
                }
                bloque.reset();
                terminado = !producir(bloque);
                listo = bloque.toByteArray();
                posicion = 0;
            }
            int n = Math.min(cuantos, listo.length - posicion);
            System.arraycopy(listo, posicion, destino, desde, n);
            posicion += n;
            return n;
        }
    }

    private static boolean blanco(int c) {
        return c == 0 || c == 9 || c == 10 || c == 12 || c == 13 || c == 32;
    }

    /** ASCIIHexDecode: pares de cifras hexadecimales, sin mirar blancos, hasta {@code >}. */
    private static final class AsciiHex extends PorBloques {
        private int alto = -1;

        AsciiHex(InputStream entrada) {
            super(entrada);
        }

        @Override
        protected boolean producir(ByteArrayOutputStream salida) throws IOException {
            while (salida.size() < 8192) {
                int c = entrada.read();
                if (c < 0 || c == '>') {
                    if (alto >= 0) {
                        salida.write(alto << 4);
                    }
                    return false;
                }
                if (blanco(c)) {
                    continue;
                }
                int valor = Character.digit(c, 16);
                if (valor < 0) {
                    throw new IOException("ASCIIHexDecode con un carácter que no es hexadecimal");
                }
                if (alto < 0) {
                    alto = valor;
                } else {
                    salida.write((alto << 4) | valor);
                    alto = -1;
                }
            }
            return true;
        }
    }

    /** ASCII85Decode: grupos de cinco caracteres, {@code z} por cuatro ceros, hasta {@code ~>}. */
    private static final class Ascii85 extends PorBloques {
        Ascii85(InputStream entrada) {
            super(entrada);
        }

        @Override
        protected boolean producir(ByteArrayOutputStream salida) throws IOException {
            for (int grupos = 0; grupos < 2048; grupos++) {
                long valor = 0;
                int leidos = 0;
                while (leidos < 5) {
                    int c = entrada.read();
                    if (c < 0 || c == '~') {
                        escribirParcial(salida, valor, leidos);
                        return false;
                    }
                    if (blanco(c)) {
                        continue;
                    }
                    if (c == 'z' && leidos == 0) {
                        salida.write(new byte[4]);
                        leidos = -1;
                        break;
                    }
                    if (c < '!' || c > 'u') {
                        throw new IOException("ASCII85Decode con un carácter fuera de su alfabeto");
                    }
                    valor = valor * 85 + (c - '!');
                    leidos++;
                }
                if (leidos == 5) {
                    for (int corrimiento = 24; corrimiento >= 0; corrimiento -= 8) {
                        salida.write((int) (valor >>> corrimiento) & 0xff);
                    }
                }
            }
            return true;
        }

        private static void escribirParcial(ByteArrayOutputStream salida, long valor, int leidos) {
            if (leidos <= 1) {
                return;
            }
            for (int i = leidos; i < 5; i++) {
                valor = valor * 85 + 84;
            }
            for (int i = 0; i < leidos - 1; i++) {
                salida.write((int) (valor >>> (24 - 8 * i)) & 0xff);
            }
        }
    }

    /** RunLengthDecode: un largo y lo que dice, hasta 128. */
    private static final class RunLength extends PorBloques {
        RunLength(InputStream entrada) {
            super(entrada);
        }

        @Override
        protected boolean producir(ByteArrayOutputStream salida) throws IOException {
            for (int i = 0; i < 1024; i++) {
                int largo = entrada.read();
                if (largo < 0 || largo == 128) {
                    return false;
                }
                if (largo < 128) {
                    for (int j = 0; j <= largo; j++) {
                        int c = entrada.read();
                        if (c < 0) {
                            return false;
                        }
                        salida.write(c);
                    }
                } else {
                    int c = entrada.read();
                    if (c < 0) {
                        return false;
                    }
                    for (int j = 0; j < 257 - largo; j++) {
                        salida.write(c);
                    }
                }
            }
            return true;
        }
    }

    /** LZWDecode, con el cambio temprano de ancho que es el de siempre en PDF: códigos de 9 a 12 bits. */
    private static final class Lzw extends PorBloques {
        private static final int LIMPIAR = 256;
        private static final int FIN = 257;
        private final byte[][] tabla = new byte[4096][];
        private int siguiente;
        private int ancho;
        private byte[] anterior;
        private long bits;
        private int bitsDisponibles;

        Lzw(InputStream entrada) {
            super(entrada);
            limpiar();
        }

        private void limpiar() {
            for (int i = 0; i < 256; i++) {
                tabla[i] = new byte[] {(byte) i};
            }
            siguiente = 258;
            ancho = 9;
            anterior = null;
        }

        private int codigo() throws IOException {
            while (bitsDisponibles < ancho) {
                int c = entrada.read();
                if (c < 0) {
                    return -1;
                }
                bits = (bits << 8) | c;
                bitsDisponibles += 8;
            }
            int codigo = (int) (bits >>> (bitsDisponibles - ancho)) & ((1 << ancho) - 1);
            bitsDisponibles -= ancho;
            return codigo;
        }

        @Override
        protected boolean producir(ByteArrayOutputStream salida) throws IOException {
            for (int i = 0; i < 4096; i++) {
                int codigo = codigo();
                if (codigo < 0 || codigo == FIN) {
                    return false;
                }
                if (codigo == LIMPIAR) {
                    limpiar();
                    continue;
                }
                byte[] cadena;
                if (codigo < siguiente && tabla[codigo] != null) {
                    cadena = tabla[codigo];
                } else if (codigo == siguiente && anterior != null) {
                    cadena = new byte[anterior.length + 1];
                    System.arraycopy(anterior, 0, cadena, 0, anterior.length);
                    cadena[anterior.length] = anterior[0];
                } else {
                    throw new IOException("LZWDecode con un código fuera de la tabla");
                }
                salida.write(cadena);
                if (anterior != null && siguiente < 4096) {
                    byte[] nueva = new byte[anterior.length + 1];
                    System.arraycopy(anterior, 0, nueva, 0, anterior.length);
                    nueva[anterior.length] = cadena[0];
                    tabla[siguiente++] = nueva;
                }
                anterior = cadena;
                if (siguiente >= (1 << ancho) - 1 && ancho < 12) {
                    ancho++;
                }
            }
            return true;
        }
    }
}

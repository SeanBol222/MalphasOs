package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Antes de abrir un PDF con PDFBox, mide cuánto se decodifican sus flujos de objetos y de referencias ({@code /ObjStm}
 * y {@code /XRef}), sin guardar lo decodificado: una bomba de descompresión —unos megas que se inflan a gigas justo
 * donde viven las páginas— se rechaza en un segundo, tenga el servidor la memoria que tenga (V77). PDFBox infla esos
 * flujos enteros en memoria y no respeta un tope para ellos.
 *
 * <p><b>Cómo encuentra los flujos.</b> Recorre el archivo de principio a fin, objeto por objeto ({@code N G obj}), con
 * un lector de la sintaxis de los objetos de PDF que no decodifica nada: lee el diccionario entero, sea cual sea su
 * largo, decide por su {@code /Type} y salta los datos del flujo por su {@code /Length} o hasta {@code endstream}. Los
 * datos de un flujo no se recorren buscando objetos. La cadena de filtros se aplica en su orden, con los nombres
 * completos o abreviados y en un nombre suelto o en una lista ({@link PdfStreamFilters}).
 *
 * <p><b>Lo que no se puede medir, no se abre</b>: un diccionario de flujo que no se deja leer, o un flujo de objetos o
 * de referencias con un filtro que no se sabe decodificar o con datos que no son lo que dicen. Mejor rechazar un PDF
 * raro que abrir una bomba. La única excepción es el flujo de objetos de un documento cifrado: sus datos están
 * cifrados y aquí no se pueden decodificar; lo mide después el inspector, con el documento ya abierto por PDFBox, que
 * los descifra sin decodificarlos.
 */
final class ObjectStreamInflationBound {

    /** Mucho más de lo que suman los flujos de objetos de un certificado de 30 páginas, y lejos de la memoria. */
    static final long MAXIMO_INFLADO = 64L * 1024 * 1024;

    /** Por qué un PDF no se abre: no se dice nada de su contenido. */
    static final class NoSeAbre extends Exception {
        NoSeAbre(String motivo) {
            super(motivo);
        }
    }

    private static final int PROFUNDIDAD_MAXIMA = 64;

    private ObjectStreamInflationBound() {
    }

    /**
     * Mide los flujos de objetos y de referencias del archivo.
     *
     * @return si el documento está cifrado, para que el inspector mida después sus flujos de objetos
     * @throws NoSeAbre si pasan del tope o si alguno no se puede medir
     */
    static boolean medir(byte[] pdf, long maximo) throws NoSeAbre {
        Lector lector = new Lector(pdf);
        List<Map<String, Object>> diccionariosDeFlujo = new ArrayList<>();
        List<int[]> datosDeFlujo = new ArrayList<>();
        boolean cifrado = false;

        int i = 0;
        while ((i = lector.siguienteCabecera(i)) >= 0) {
            int despues = i;
            Object valor;
            try {
                lector.posicion = despues;
                valor = lector.objeto(0);
            } catch (IOException noSeLee) {
                if (lector.hayFlujoAntesDeEndobj(despues)) {
                    throw new NoSeAbre("un diccionario de flujo que no se deja leer");
                }
                i = despues;
                continue;
            }

            if (valor instanceof Map<?, ?> diccionario && lector.empiezaFlujo()) {
                int inicio = lector.posicion;
                int fin = lector.finDelFlujo(inicio, diccionario.get("Length"));
                @SuppressWarnings("unchecked")
                Map<String, Object> suyo = (Map<String, Object>) diccionario;
                if (fin < 0) {
                    if (esDeObjetosODeReferencias(suyo)) {
                        throw new NoSeAbre("un flujo de objetos sin fin");
                    }
                    break;
                }
                diccionariosDeFlujo.add(suyo);
                datosDeFlujo.add(new int[] {inicio, fin});
                cifrado |= suyo.containsKey("Encrypt");
                i = fin;
            } else {
                i = Math.max(lector.posicion, despues);
            }
        }
        cifrado |= lector.trailerConEncrypt();

        long total = 0;
        for (int k = 0; k < diccionariosDeFlujo.size(); k++) {
            Map<String, Object> diccionario = diccionariosDeFlujo.get(k);
            boolean deReferencias = "XRef".equals(diccionario.get("Type"));
            boolean deObjetos = "ObjStm".equals(diccionario.get("Type"));
            // El de objetos de un documento cifrado se mide después, ya descifrado: aquí sus datos son ilegibles.
            if (!deReferencias && !(deObjetos && !cifrado)) {
                continue;
            }
            int[] datos = datosDeFlujo.get(k);
            total += contar(new ByteArrayInputStream(pdf, datos[0], datos[1] - datos[0]), filtros(diccionario),
                    maximo - total);
            if (total > maximo) {
                throw new NoSeAbre("los flujos de objetos se inflan por encima del tope");
            }
        }

        return cifrado;
    }

    /** Cuenta un flujo por su cadena de filtros; lo que no se sabe decodificar no se abre. */
    static long contar(InputStream crudo, List<String> filtros, long quedan) throws NoSeAbre {
        try {
            return PdfStreamFilters.contar(crudo, filtros, quedan);
        } catch (IOException noSeMide) {
            throw new NoSeAbre("un flujo de objetos que no se puede medir");
        }
    }

    private static boolean esDeObjetosODeReferencias(Map<String, Object> diccionario) {
        Object tipo = diccionario.get("Type");
        return "ObjStm".equals(tipo) || "XRef".equals(tipo);
    }

    /**
     * Los filtros de un diccionario: un nombre suelto, una lista de nombres o ninguno. Los nombres llegan como
     * {@code String}, ya sin la barra y con sus {@code #xx} resueltos.
     */
    private static List<String> filtros(Map<String, Object> diccionario) throws NoSeAbre {
        Object filtro = diccionario.containsKey("Filter") ? diccionario.get("Filter") : diccionario.get("F");
        List<String> nombres = new ArrayList<>();
        if (filtro == null) {
            return nombres;
        }
        if (filtro instanceof String nombre) {
            nombres.add(nombre);
            return nombres;
        }
        if (filtro instanceof List<?> lista) {
            for (Object elemento : lista) {
                if (!(elemento instanceof String nombre)) {
                    throw new NoSeAbre("una cadena de filtros que no se deja leer");
                }
                nombres.add(nombre);
            }
            return nombres;
        }
        throw new NoSeAbre("una cadena de filtros que no se deja leer");
    }

    /** Una referencia indirecta, {@code N G R}. */
    private record Referencia(long numero, long generacion) {
    }

    /** Un texto o una cadena hexadecimal: aquí no interesa lo que dice. */
    private record Texto() {
    }

    /** El lector de la sintaxis de los objetos de PDF, sobre los bytes, sin decodificar ningún flujo. */
    private static final class Lector {
        private final byte[] pdf;
        private int posicion;

        Lector(byte[] pdf) {
            this.pdf = pdf;
        }

        private static boolean blanco(int c) {
            return c == 0 || c == 9 || c == 10 || c == 12 || c == 13 || c == 32;
        }

        private static boolean delimitador(int c) {
            return c == '(' || c == ')' || c == '<' || c == '>' || c == '[' || c == ']' || c == '{' || c == '}'
                    || c == '/' || c == '%';
        }

        private static boolean cifra(int c) {
            return c >= '0' && c <= '9';
        }

        /** La posición justo después de la siguiente cabecera {@code N G obj} desde {@code desde}, o -1. */
        int siguienteCabecera(int desde) {
            for (int i = Math.max(desde, 0); i + 3 <= pdf.length; i++) {
                if (pdf[i] != 'o' || pdf[i + 1] != 'b' || pdf[i + 2] != 'j') {
                    continue;
                }
                if (i + 3 < pdf.length && !blanco(pdf[i + 3]) && !delimitador(pdf[i + 3])) {
                    continue;
                }
                int j = i - 1;
                if (j < 0 || !blanco(pdf[j])) {
                    continue;
                }
                while (j >= 0 && blanco(pdf[j])) {
                    j--;
                }
                int finGeneracion = j;
                while (j >= 0 && cifra(pdf[j])) {
                    j--;
                }
                if (j == finGeneracion || j < 0 || !blanco(pdf[j])) {
                    continue;
                }
                while (j >= 0 && blanco(pdf[j])) {
                    j--;
                }
                int finNumero = j;
                while (j >= 0 && cifra(pdf[j])) {
                    j--;
                }
                if (j == finNumero || (j >= 0 && !blanco(pdf[j]) && !delimitador(pdf[j]))) {
                    continue;
                }
                return i + 3;
            }
            return -1;
        }

        private void saltarBlancos() {
            while (posicion < pdf.length) {
                int c = pdf[posicion];
                if (blanco(c)) {
                    posicion++;
                } else if (c == '%') {
                    while (posicion < pdf.length && pdf[posicion] != '\n' && pdf[posicion] != '\r') {
                        posicion++;
                    }
                } else {
                    return;
                }
            }
        }

        Object objeto(int profundidad) throws IOException {
            if (profundidad > PROFUNDIDAD_MAXIMA) {
                throw new IOException("demasiado anidado");
            }
            saltarBlancos();
            if (posicion >= pdf.length) {
                throw new IOException("fin del archivo");
            }
            int c = pdf[posicion];
            if (c == '<' && posicion + 1 < pdf.length && pdf[posicion + 1] == '<') {
                return diccionario(profundidad);
            }
            if (c == '<') {
                return hexadecimal();
            }
            if (c == '[') {
                return lista(profundidad);
            }
            if (c == '(') {
                return literal();
            }
            if (c == '/') {
                return nombre();
            }
            if (cifra(c) || c == '+' || c == '-' || c == '.') {
                return numeroOReferencia();
            }
            String palabra = palabra();
            return switch (palabra) {
                case "true", "false", "null" -> palabra;
                default -> throw new IOException("palabra inesperada");
            };
        }

        private Map<String, Object> diccionario(int profundidad) throws IOException {
            posicion += 2;
            Map<String, Object> diccionario = new LinkedHashMap<>();
            while (true) {
                saltarBlancos();
                if (posicion + 1 < pdf.length && pdf[posicion] == '>' && pdf[posicion + 1] == '>') {
                    posicion += 2;
                    return diccionario;
                }
                if (posicion >= pdf.length || pdf[posicion] != '/') {
                    throw new IOException("clave que no es un nombre");
                }
                String clave = nombre();
                Object valor = objeto(profundidad + 1);
                diccionario.put(clave, valor);
            }
        }

        private List<Object> lista(int profundidad) throws IOException {
            posicion++;
            List<Object> lista = new ArrayList<>();
            while (true) {
                saltarBlancos();
                if (posicion >= pdf.length) {
                    throw new IOException("lista sin cerrar");
                }
                if (pdf[posicion] == ']') {
                    posicion++;
                    return lista;
                }
                lista.add(objeto(profundidad + 1));
            }
        }

        /** Un nombre sin la barra, con sus {@code #xx} resueltos. */
        private String nombre() throws IOException {
            posicion++;
            StringBuilder nombre = new StringBuilder();
            while (posicion < pdf.length && !blanco(pdf[posicion]) && !delimitador(pdf[posicion])) {
                int c = pdf[posicion] & 0xff;
                if (c == '#' && posicion + 2 < pdf.length) {
                    int alto = Character.digit(pdf[posicion + 1], 16);
                    int bajo = Character.digit(pdf[posicion + 2], 16);
                    if (alto < 0 || bajo < 0) {
                        throw new IOException("nombre con un escape roto");
                    }
                    nombre.append((char) ((alto << 4) | bajo));
                    posicion += 3;
                } else {
                    nombre.append((char) c);
                    posicion++;
                }
            }
            return nombre.toString();
        }

        private Texto hexadecimal() throws IOException {
            posicion++;
            while (posicion < pdf.length && pdf[posicion] != '>') {
                posicion++;
            }
            if (posicion >= pdf.length) {
                throw new IOException("cadena sin cerrar");
            }
            posicion++;
            return new Texto();
        }

        private Texto literal() throws IOException {
            posicion++;
            int abiertos = 1;
            while (posicion < pdf.length && abiertos > 0) {
                int c = pdf[posicion];
                if (c == '\\') {
                    posicion += 2;
                    continue;
                }
                if (c == '(') {
                    abiertos++;
                } else if (c == ')') {
                    abiertos--;
                }
                posicion++;
            }
            if (abiertos > 0) {
                throw new IOException("cadena sin cerrar");
            }
            return new Texto();
        }

        private String palabra() {
            int inicio = posicion;
            while (posicion < pdf.length && !blanco(pdf[posicion]) && !delimitador(pdf[posicion])) {
                posicion++;
            }
            return new String(pdf, inicio, posicion - inicio, StandardCharsets.ISO_8859_1);
        }

        private Object numeroOReferencia() throws IOException {
            String primero = palabra();
            Long numero = entero(primero);
            if (numero == null) {
                try {
                    return Double.parseDouble(primero);
                } catch (NumberFormatException noEsNumero) {
                    throw new IOException("número roto");
                }
            }
            int vuelta = posicion;
            saltarBlancos();
            if (posicion < pdf.length && cifra(pdf[posicion])) {
                Long generacion = entero(palabra());
                saltarBlancos();
                if (generacion != null && posicion < pdf.length && pdf[posicion] == 'R'
                        && (posicion + 1 >= pdf.length || blanco(pdf[posicion + 1])
                                || delimitador(pdf[posicion + 1]))) {
                    posicion++;
                    return new Referencia(numero, generacion);
                }
            }
            posicion = vuelta;
            return numero;
        }

        private static Long entero(String texto) {
            if (texto.isEmpty() || texto.length() > 18) {
                return null;
            }
            for (int k = 0; k < texto.length(); k++) {
                char c = texto.charAt(k);
                if (!(cifra(c) || (k == 0 && (c == '+' || c == '-')))) {
                    return null;
                }
            }
            try {
                return Long.parseLong(texto.startsWith("+") ? texto.substring(1) : texto);
            } catch (NumberFormatException noEsEntero) {
                return null;
            }
        }

        /** Tras el diccionario, la palabra {@code stream} y su fin de línea: deja la posición en los datos. */
        boolean empiezaFlujo() {
            int vuelta = posicion;
            saltarBlancos();
            if (posicion + 6 <= pdf.length && new String(pdf, posicion, 6, StandardCharsets.ISO_8859_1)
                    .equals("stream")) {
                int p = posicion + 6;
                if (p < pdf.length && pdf[p] == '\r') {
                    p++;
                }
                if (p < pdf.length && pdf[p] == '\n') {
                    p++;
                }
                posicion = p;
                return true;
            }
            posicion = vuelta;
            return false;
        }

        /** Dónde acaban los datos: por un {@code /Length} directo que llega a {@code endstream}, o buscándolo. */
        int finDelFlujo(int inicio, Object largo) {
            if (largo instanceof Long n && n >= 0 && inicio + n <= pdf.length) {
                int p = (int) (inicio + n);
                int q = p;
                while (q < pdf.length && blanco(pdf[q])) {
                    q++;
                }
                if (comienza(q, "endstream")) {
                    return p;
                }
            }
            int fin = buscar("endstream", inicio);
            return fin < 0 ? -1 : fin;
        }

        /** Si entre esta posición y el siguiente {@code endobj} aparece la palabra {@code stream}. */
        boolean hayFlujoAntesDeEndobj(int desde) {
            int finObjeto = buscar("endobj", desde);
            int flujo = buscar("stream", desde);
            return flujo >= 0 && (finObjeto < 0 || flujo < finObjeto);
        }

        /** Si algún tráiler clásico declara {@code /Encrypt}. */
        boolean trailerConEncrypt() {
            for (int i = buscar("trailer", 0); i >= 0; i = buscar("trailer", i + 7)) {
                posicion = i + 7;
                try {
                    if (objeto(0) instanceof Map<?, ?> trailer && trailer.containsKey("Encrypt")) {
                        return true;
                    }
                } catch (IOException noSeLee) {
                    // Un tráiler roto no dice que no haya cifrado: PDFBox lo verá al abrirlo.
                }
            }
            return false;
        }

        private boolean comienza(int en, String palabra) {
            if (en + palabra.length() > pdf.length) {
                return false;
            }
            for (int k = 0; k < palabra.length(); k++) {
                if (pdf[en + k] != palabra.charAt(k)) {
                    return false;
                }
            }
            return true;
        }

        private int buscar(String palabra, int desde) {
            for (int i = Math.max(desde, 0); i + palabra.length() <= pdf.length; i++) {
                if (comienza(i, palabra)) {
                    return i;
                }
            }
            return -1;
        }
    }
}

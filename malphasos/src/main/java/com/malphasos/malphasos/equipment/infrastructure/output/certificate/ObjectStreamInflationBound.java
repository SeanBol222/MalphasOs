package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Antes de abrir un PDF con PDFBox, mide cuánto se decodifican los flujos que PDFBox infla enteros en memoria mientras
 * lo abre —los de referencias y, si su tabla está rota, los de objetos que su reparación encuentra—, sin guardar lo
 * decodificado: una bomba de descompresión —unos megas que se inflan a gigas— se rechaza en un segundo, tenga el
 * servidor la memoria que tenga (V77). Es la primera línea; la segunda, {@link CrossReferenceReader}, mide con la
 * tabla de referencias del propio PDFBox los flujos de objetos que el documento usa, antes de que se lea ninguno.
 *
 * <p><b>Cómo encuentra los flujos: como los encuentra PDFBox</b>, no como dice el archivo que son. Recorre el archivo
 * objeto por objeto ({@code N G obj}), con un lector de la sintaxis de PDF que no decodifica nada y que, como el de
 * PDFBox al reparar, no pide un blanco antes del número ni se pierde con un comentario dentro de la cabecera. Un flujo
 * es de objetos o de referencias si su {@code /Type} lo dice —también cuando el {@code /Type} es una referencia a un
 * objeto simple— <b>o si tiene las claves que lo hacen uno</b>, {@code /N} con {@code /First} o {@code /W} con
 * {@code /Size}, diga lo que diga su {@code /Type} o aunque no lo tenga. Y además mide lo que PDFBox lee por su cuenta:
 * el flujo que empieza en cada {@code startxref}, {@code /Prev} y {@code /XRefStm}, que PDFBox decodifica sin mirar su
 * tipo, y el que su reparación encuentra yendo hacia atrás desde cada {@code /ObjStm} o {@code /XRef} escritos en el
 * archivo, con su mismo recorrido. La cadena de filtros se aplica en su orden ({@link PdfStreamFilters}), y
 * {@code /Filter} y {@code /Length} se resuelven cuando son referencias a objetos simples.
 *
 * <p><b>Lo que no se puede medir, no se abre</b>: un diccionario de flujo que no se deja leer, o uno de esos flujos con
 * un filtro que no se sabe decodificar o con datos que no son lo que dicen. Mejor rechazar un PDF raro que abrir una
 * bomba. La única excepción es el flujo de objetos de un documento cifrado: sus datos están cifrados y aquí no se
 * pueden decodificar; lo mide {@link CrossReferenceReader}, con los datos ya descifrados por PDFBox.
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

    /** Hasta dónde busca hacia atrás la reparación de PDFBox la cabecera de un {@code /ObjStm} o un {@code /XRef}. */
    private static final int PASOS_HACIA_ATRAS = 40;

    private ObjectStreamInflationBound() {
    }

    /** Un objeto del archivo: dónde empieza su cabecera, su número y dónde sigue tras {@code obj}. */
    private record Cabecera(int inicio, long numero, int despues) {
    }

    /** Un flujo: su diccionario y dónde están sus datos. */
    private record Flujo(Map<String, Object> diccionario, int datosInicio, int datosFin) {
    }

    /** Un flujo que se va a medir, y si es de referencias: esos nunca van cifrados. */
    private record PorMedir(Flujo flujo, boolean deReferencias) {
    }

    /**
     * Mide los flujos que PDFBox infla al abrir el archivo.
     *
     * @throws NoSeAbre si pasan del tope o si alguno no se puede medir
     */
    static void medir(byte[] pdf, long maximo) throws NoSeAbre {
        try {
            medirTodo(new Lector(pdf), pdf, maximo);
        } catch (Lector.Agotado agotado) {
            throw new NoSeAbre("un PDF que no se deja recorrer en un tiempo razonable");
        }
    }

    private static void medirTodo(Lector lector, byte[] pdf, long maximo) throws NoSeAbre {
        Map<Long, List<Object>> simples = lector.objetosSimples();
        Map<Integer, PorMedir> porMedir = new LinkedHashMap<>();
        List<Map<?, ?>> diccionarios = new ArrayList<>(lector.trailers());

        int i = 0;
        Cabecera cabecera;
        while ((cabecera = lector.siguienteCabecera(i)) != null) {
            Object valor = lector.leer(cabecera, simples);
            if (valor instanceof Flujo flujo) {
                Map<String, Object> diccionario = flujo.diccionario();
                diccionarios.add(diccionario);
                boolean deReferencias = algunoEs(diccionario.get("Type"), "XRef", simples)
                        || (diccionario.containsKey("W") && diccionario.containsKey("Size"));
                boolean deObjetos = algunoEs(diccionario.get("Type"), "ObjStm", simples)
                        || (diccionario.containsKey("N") && diccionario.containsKey("First"));
                if (deReferencias || deObjetos) {
                    porMedir.merge(flujo.datosInicio(), new PorMedir(flujo, deReferencias),
                            ObjectStreamInflationBound::unir);
                }
                i = flujo.datosFin();
            } else if (valor == Lector.SIN_FIN) {
                break;
            } else {
                if (valor instanceof Map<?, ?> diccionario) {
                    diccionarios.add(diccionario);
                }
                i = Math.max(lector.posicion, cabecera.despues());
            }
        }

        // Lo que PDFBox lee como flujo de referencias, sin mirar su tipo.
        List<Long> desplazamientos = new ArrayList<>(lector.startxref());
        for (Map<?, ?> diccionario : diccionarios) {
            for (String clave : List.of("Prev", "XRefStm")) {
                if (diccionario.get(clave) instanceof Long desplazamiento) {
                    desplazamientos.add(desplazamiento);
                }
            }
        }
        for (long desplazamiento : desplazamientos) {
            if (desplazamiento >= 0 && desplazamiento < pdf.length
                    && lector.leerEn((int) desplazamiento, simples) instanceof Flujo flujo) {
                porMedir.merge(flujo.datosInicio(), new PorMedir(flujo, true), ObjectStreamInflationBound::unir);
            }
        }

        // Lo que la reparación de PDFBox lee yendo hacia atrás desde las letras /ObjStm y /XRef.
        for (String letras : List.of("/ObjStm", "/XRef")) {
            for (int en = lector.buscar(letras, 0); en >= 0; en = lector.buscar(letras, en + 1)) {
                Cabecera atras = lector.cabeceraHaciaAtras(en);
                if (atras != null && lector.leer(atras, simples) instanceof Flujo flujo) {
                    porMedir.merge(flujo.datosInicio(), new PorMedir(flujo, letras.equals("/XRef")),
                            ObjectStreamInflationBound::unir);
                }
            }
        }

        boolean cifrado = diccionarios.stream().anyMatch(diccionario -> diccionario.containsKey("Encrypt"));
        long total = 0;
        for (PorMedir medir : porMedir.values()) {
            Flujo flujo = medir.flujo();
            try {
                total += contar(new ByteArrayInputStream(pdf, flujo.datosInicio(),
                                flujo.datosFin() - flujo.datosInicio()),
                        filtros(flujo.diccionario(), simples), maximo - total);
            } catch (NoSeAbre noSeMide) {
                // Los datos de un flujo de objetos de un documento cifrado son ilegibles aquí: los mide después
                // CrossReferenceReader, descifrados por PDFBox. Uno de referencias nunca va cifrado.
                if (cifrado && !medir.deReferencias()) {
                    continue;
                }
                throw noSeMide;
            }
            if (total > maximo) {
                throw new NoSeAbre("los flujos de objetos se inflan por encima del tope");
            }
        }
    }

    private static PorMedir unir(PorMedir uno, PorMedir otro) {
        return new PorMedir(uno.flujo(), uno.deReferencias() || otro.deReferencias());
    }

    /**
     * Los números de objeto a los que apuntan {@code /Length} y {@code /Filter} del flujo que empieza en
     * {@code desplazamiento}: PDFBox los lee al leer el flujo. Exige que ahí esté la cabecera de ese objeto.
     */
    static List<Long> referenciasDeLargoYFiltros(byte[] pdf, long desplazamiento, long numero) throws NoSeAbre {
        try {
            return referenciasDeLargoYFiltros(new Lector(pdf), pdf, desplazamiento, numero);
        } catch (Lector.Agotado agotado) {
            throw new NoSeAbre("un PDF que no se deja recorrer en un tiempo razonable");
        }
    }

    private static List<Long> referenciasDeLargoYFiltros(Lector lector, byte[] pdf, long desplazamiento, long numero)
            throws NoSeAbre {
        if (desplazamiento < 0 || desplazamiento >= pdf.length) {
            throw new NoSeAbre("un flujo de objetos fuera del archivo");
        }
        Cabecera cabecera = lector.cabeceraEn(lector.saltarBlancosYComentarios((int) desplazamiento));
        if (cabecera == null || cabecera.numero() != numero) {
            throw new NoSeAbre("un flujo de objetos que no está donde dice la tabla");
        }
        Object valor;
        try {
            lector.posicion = cabecera.despues();
            valor = lector.objeto(0);
        } catch (IOException noSeLee) {
            throw new NoSeAbre("un flujo de objetos que no se deja leer");
        }
        List<Long> numeros = new ArrayList<>();
        if (valor instanceof Map<?, ?> diccionario) {
            List<Object> valores = new ArrayList<>();
            valores.add(diccionario.get("Length"));
            valores.add(diccionario.get("Filter"));
            if (diccionario.get("Filter") instanceof List<?> lista) {
                valores.addAll(lista);
            }
            for (Object uno : valores) {
                if (uno instanceof Referencia referencia) {
                    numeros.add(referencia.numero());
                }
            }
        }
        return numeros;
    }

    /** Cuenta un flujo por su cadena de filtros; lo que no se sabe decodificar no se abre. */
    static long contar(InputStream crudo, List<String> filtros, long quedan) throws NoSeAbre {
        try {
            return PdfStreamFilters.contar(crudo, filtros, quedan);
        } catch (IOException noSeMide) {
            throw new NoSeAbre("un flujo de objetos que no se puede medir");
        }
    }

    /** Un flujo sin fin que podría ser de objetos o de referencias: su tipo no dice claramente otra cosa. */
    private static boolean puedeSerDeObjetosODeReferencias(Map<String, Object> diccionario) {
        Object tipo = diccionario.get("Type");
        return "ObjStm".equals(tipo) || "XRef".equals(tipo) || !(tipo instanceof String)
                || (diccionario.containsKey("N") && diccionario.containsKey("First"))
                || (diccionario.containsKey("W") && diccionario.containsKey("Size"));
    }

    /** Si el valor, o alguno de los objetos simples a los que apunta, es ese nombre. */
    private static boolean algunoEs(Object valor, String nombre, Map<Long, List<Object>> simples) {
        return candidatos(valor, simples).contains(nombre);
    }

    /**
     * Lo que puede valer un valor: él mismo, o lo que dice cada objeto simple con ese número —un archivo puede
     * definir un número dos veces, y no se sabe cuál toma PDFBox—, siguiendo unas pocas referencias.
     */
    private static List<Object> candidatos(Object valor, Map<Long, List<Object>> simples) {
        List<Object> hechos = new ArrayList<>();
        List<Object> pendientes = new ArrayList<>(List.of(valor == null ? FALTA : valor));
        for (int saltos = 0; saltos < 8 && !pendientes.isEmpty(); saltos++) {
            List<Object> siguientes = new ArrayList<>();
            for (Object uno : pendientes) {
                if (uno instanceof Referencia referencia) {
                    siguientes.addAll(simples.getOrDefault(referencia.numero(), List.of()));
                } else {
                    hechos.add(uno);
                }
            }
            pendientes = siguientes;
        }
        return hechos;
    }

    /**
     * Los filtros de un diccionario: un nombre suelto, una lista de nombres o ninguno, también por referencia. Los
     * nombres llegan como {@code String}, ya sin la barra y con sus {@code #xx} resueltos. Si una referencia puede
     * valer dos cosas distintas, no se sabe qué decodifica PDFBox y no se abre.
     */
    private static List<String> filtros(Map<String, Object> diccionario, Map<Long, List<Object>> simples)
            throws NoSeAbre {
        Object filtro = unico(diccionario.containsKey("Filter") ? diccionario.get("Filter") : diccionario.get("F"),
                simples);
        List<String> nombres = new ArrayList<>();
        if (filtro == FALTA || filtro == null) {
            return nombres;
        }
        if (filtro instanceof String nombre) {
            nombres.add(nombre);
            return nombres;
        }
        if (filtro instanceof List<?> lista) {
            for (Object elemento : lista) {
                if (!(unico(elemento, simples) instanceof String nombre)) {
                    throw new NoSeAbre("una cadena de filtros que no se deja leer");
                }
                nombres.add(nombre);
            }
            return nombres;
        }
        throw new NoSeAbre("una cadena de filtros que no se deja leer");
    }

    private static Object unico(Object valor, Map<Long, List<Object>> simples) throws NoSeAbre {
        List<Object> posibles = candidatos(valor, simples).stream().distinct().toList();
        if (posibles.size() > 1) {
            throw new NoSeAbre("una cadena de filtros que no se deja leer");
        }
        return posibles.isEmpty() ? null : posibles.get(0);
    }

    /** Una referencia indirecta, {@code N G R}. */
    private record Referencia(long numero, long generacion) {
    }

    /** Un texto o una cadena hexadecimal: aquí no interesa lo que dice. */
    private record Texto() {
    }

    /** Un valor que el diccionario no trae. */
    private static final Object FALTA = new Object();

    /** El lector de la sintaxis de los objetos de PDF, sobre los bytes, sin decodificar ningún flujo. */
    private static final class Lector {

        /** El trabajo pasó de lo razonable: un archivo hecho para que recorrerlo cueste el cuadrado de su tamaño. */
        static final class Agotado extends RuntimeException {
            Agotado() {
                super(null, null, false, false);
            }
        }

        /** Un flujo sin fin: el resto del archivo es suyo. */
        static final Object SIN_FIN = new Object();

        /** Lo más que se lee de un objeto simple: un número, un nombre, una referencia o una lista corta. */
        private static final int LARGO_SIMPLE = 1024;

        private final byte[] pdf;
        private final long trabajoMaximo;
        private long trabajo;
        private int posicion;
        private int hasta = Integer.MAX_VALUE;

        Lector(byte[] pdf) {
            this.pdf = pdf;
            this.trabajoMaximo = 64L * pdf.length + 1_000_000;
        }

        private void gastar(int bytes) {
            trabajo += bytes;
            if (trabajo > trabajoMaximo) {
                throw new Agotado();
            }
        }

        /** El objeto de esa cabecera: un {@link Flujo}, otro valor, {@link #SIN_FIN} o {@code null} si no se lee. */
        Object leer(Cabecera cabecera, Map<Long, List<Object>> simples) throws NoSeAbre {
            Object valor;
            try {
                posicion = cabecera.despues();
                valor = objeto(0);
            } catch (IOException noSeLee) {
                if (hayFlujoAntesDeEndobj(cabecera.despues())) {
                    throw new NoSeAbre("un diccionario de flujo que no se deja leer");
                }
                posicion = cabecera.despues();
                return null;
            }
            if (valor instanceof Map<?, ?> diccionario && empiezaFlujo()) {
                @SuppressWarnings("unchecked")
                Map<String, Object> suyo = (Map<String, Object>) diccionario;
                int inicio = posicion;
                int fin = finDelFlujo(inicio, candidatos(suyo.get("Length"), simples));
                if (fin < 0) {
                    if (puedeSerDeObjetosODeReferencias(suyo)) {
                        throw new NoSeAbre("un flujo de objetos sin fin");
                    }
                    return SIN_FIN;
                }
                return new Flujo(suyo, inicio, fin);
            }
            return valor;
        }

        /** El objeto que empieza en ese desplazamiento, como lo lee PDFBox en una referencia cruzada. */
        Object leerEn(int desplazamiento, Map<Long, List<Object>> simples) throws NoSeAbre {
            Cabecera cabecera = cabeceraEn(saltarBlancosYComentarios(desplazamiento));
            return cabecera == null ? null : leer(cabecera, simples);
        }

        /**
         * Los objetos que no son diccionarios —números, nombres, referencias, listas cortas— por número, todos los que
         * aparezcan con ese número: para resolver {@code /Type 8 0 R} o {@code /Length 9 0 R}.
         */
        Map<Long, List<Object>> objetosSimples() {
            Map<Long, List<Object>> simples = new HashMap<>();
            Cabecera cabecera;
            for (int i = 0; (cabecera = siguienteCabecera(i)) != null; i = cabecera.despues()) {
                posicion = cabecera.despues();
                hasta = posicion + LARGO_SIMPLE;
                try {
                    saltarBlancos();
                    if (posicion < pdf.length && !(pdf[posicion] == '<' || pdf[posicion] == '(')) {
                        Object valor = objeto(0);
                        simples.computeIfAbsent(cabecera.numero(), numero -> new ArrayList<>()).add(valor);
                    }
                } catch (IOException noEsSimple) {
                    // Un diccionario, una cadena o algo roto: no resuelve ninguna referencia.
                } finally {
                    hasta = Integer.MAX_VALUE;
                }
            }
            return simples;
        }

        /** Los diccionarios que siguen a cada palabra {@code trailer}. */
        List<Map<?, ?>> trailers() {
            List<Map<?, ?>> trailers = new ArrayList<>();
            for (int i = buscar("trailer", 0); i >= 0; i = buscar("trailer", i + 7)) {
                posicion = i + 7;
                try {
                    if (objeto(0) instanceof Map<?, ?> trailer) {
                        trailers.add(trailer);
                    }
                } catch (IOException noSeLee) {
                    // Un tráiler roto: PDFBox lo reconstruye, y lo que lea por su cuenta se mide igual.
                }
            }
            return trailers;
        }

        /** El número que sigue a cada palabra {@code startxref}. */
        List<Long> startxref() {
            List<Long> desplazamientos = new ArrayList<>();
            for (int i = buscar("startxref", 0); i >= 0; i = buscar("startxref", i + 9)) {
                posicion = i + 9;
                saltarBlancos();
                Long desplazamiento = entero(palabra());
                if (desplazamiento != null) {
                    desplazamientos.add(desplazamiento);
                }
            }
            return desplazamientos;
        }

        /**
         * La cabecera que la reparación de PDFBox 3.0.3 encuentra para unas letras en {@code letras}: busca
         * {@code " obj"} hacia atrás, de diez en diez bytes y hasta 400, y la primera que encuentra decide; vale si
         * antes tiene una cifra, un espacio y el número del objeto ({@code BruteForceParser}).
         */
        Cabecera cabeceraHaciaAtras(int letras) {
            for (int paso = 1; paso < PASOS_HACIA_ATRAS; paso++) {
                int desde = letras - paso * 10;
                if (desde <= 0) {
                    return null;
                }
                for (int j = 0; j < 10; j++) {
                    int q = desde + j;
                    if (!comienza(q, " obj")) {
                        continue;
                    }
                    int t = q - 1;
                    if (t < 1 || !cifra(pdf[t]) || pdf[t - 1] != ' ') {
                        return null;
                    }
                    t -= 2;
                    int cifras = 0;
                    while (t > 6 && cifra(pdf[t])) {
                        t--;
                        cifras++;
                    }
                    return cifras > 0 ? cabeceraEn(t + 1) : null;
                }
            }
            return null;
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

        /**
         * La siguiente cabecera {@code N G obj} desde {@code desde}, como la lee PDFBox al repararla: sin exigir un
         * blanco antes del número —{@code endobj2 0 obj}— y con blancos o comentarios entre sus partes.
         */
        Cabecera siguienteCabecera(int desde) {
            for (int i = Math.max(desde, 0); i < pdf.length; i++) {
                gastar(1);
                if (!cifra(pdf[i]) || (i > 0 && cifra(pdf[i - 1]))) {
                    continue;
                }
                Cabecera cabecera = cabeceraEn(i);
                if (cabecera != null) {
                    return cabecera;
                }
            }
            return null;
        }

        Cabecera cabeceraEn(int inicio) {
            gastar(1);
            int p = inicio;
            long numero = 0;
            while (p < pdf.length && cifra(pdf[p])) {
                if (p - inicio > 18) {
                    return null;
                }
                numero = numero * 10 + (pdf[p] - '0');
                p++;
            }
            int separado = p;
            p = saltarBlancosYComentarios(p);
            if (p == separado || p >= pdf.length || !cifra(pdf[p])) {
                return null;
            }
            while (p < pdf.length && cifra(pdf[p])) {
                p++;
            }
            p = saltarBlancosYComentarios(p);
            if (!comienza(p, "obj")) {
                return null;
            }
            int despues = p + 3;
            if (despues < pdf.length && !blanco(pdf[despues]) && !delimitador(pdf[despues])) {
                return null;
            }
            return new Cabecera(inicio, numero, despues);
        }

        int saltarBlancosYComentarios(int desde) {
            int p = desde;
            while (p < pdf.length) {
                gastar(1);
                if (blanco(pdf[p])) {
                    p++;
                } else if (pdf[p] == '%') {
                    while (p < pdf.length && pdf[p] != '\n' && pdf[p] != '\r') {
                        gastar(1);
                        p++;
                    }
                } else {
                    return p;
                }
            }
            return p;
        }

        private void saltarBlancos() {
            while (posicion < pdf.length) {
                gastar(1);
                int c = pdf[posicion];
                if (blanco(c)) {
                    posicion++;
                } else if (c == '%') {
                    while (posicion < pdf.length && pdf[posicion] != '\n' && pdf[posicion] != '\r') {
                        gastar(1);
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
            if (posicion >= pdf.length || posicion > hasta) {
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
                gastar(1);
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
                gastar(1);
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
                gastar(1);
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
                gastar(1);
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

        /**
         * Dónde acaban los datos: por un {@code /Length} que llega a {@code endstream} —directo o resuelto; si puede
         * valer varias cosas, el más largo—, o buscándolo.
         */
        int finDelFlujo(int inicio, List<Object> largos) {
            int fin = -1;
            for (Object largo : largos) {
                if (largo instanceof Long n && n >= 0 && inicio + n <= pdf.length) {
                    int p = (int) (inicio + n);
                    int q = p;
                    while (q < pdf.length && blanco(pdf[q])) {
                        q++;
                    }
                    if (comienza(q, "endstream")) {
                        fin = Math.max(fin, p);
                    }
                }
            }
            if (fin >= 0) {
                return fin;
            }
            int buscado = buscar("endstream", inicio);
            return buscado < 0 ? -1 : buscado;
        }

        /** Si entre esta posición y el siguiente {@code endobj} aparece la palabra {@code stream}. */
        boolean hayFlujoAntesDeEndobj(int desde) {
            int finObjeto = buscar("endobj", desde);
            int flujo = buscar("stream", desde);
            return flujo >= 0 && (finObjeto < 0 || flujo < finObjeto);
        }

        private boolean comienza(int en, String palabra) {
            gastar(1);
            if (en < 0 || en + palabra.length() > pdf.length) {
                return false;
            }
            for (int k = 0; k < palabra.length(); k++) {
                if (pdf[en + k] != palabra.charAt(k)) {
                    return false;
                }
            }
            return true;
        }

        int buscar(String palabra, int desde) {
            for (int i = Math.max(desde, 0); i + palabra.length() <= pdf.length; i++) {
                if (comienza(i, palabra)) {
                    return i;
                }
            }
            return -1;
        }
    }
}

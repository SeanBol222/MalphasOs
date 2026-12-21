package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/**
 * Las cajas del margen de las reglas {@code @page} de una plantilla ya pintada (2026-12-20): lo que Chromium pone al
 * pie de cada página —la dirección, la marca «Powered by MalphasOS», el número— no está en el cuerpo del HTML sino en
 * su CSS. Lee el CSS sin interpretarlo: respeta las comillas y los escapes, para que el {@code ;} de un
 * {@code data:image/svg+xml;base64,} o una llave escrita por el usuario no partan una declaración.
 */
public final class CajasDelMargen {

    private CajasDelMargen() {
    }

    /** Todo el CSS de la página, tal como lo escribió Thymeleaf: con sus escapes. */
    public static String css(String html) {
        return Jsoup.parse(html).select("style").stream().map(Element::data).collect(Collectors.joining("\n"));
    }

    /**
     * Los cuerpos de las reglas {@code @page} con ese selector: {@code ""} para la general, {@code ":first"} para la de
     * la primera página. Sin interpretar los escapes.
     */
    public static List<String> paginas(String html, String selector) {
        String css = css(html);
        Matcher regla = Pattern.compile("@page\\s*" + Pattern.quote(selector) + "\\s*\\{").matcher(css);
        List<String> cuerpos = new ArrayList<>();
        while (regla.find()) {
            cuerpos.add(css.substring(regla.end(), cierre(css, regla.end())));
        }

        return cuerpos;
    }

    /**
     * Las declaraciones de la caja {@code @nombre} (por ejemplo {@code bottom-center}) de las reglas {@code @page}
     * generales, con los escapes de CSS ya deshechos: {@code \B7} es «·». Vacío si ninguna la lleva; falla si la
     * llevan dos, porque Chromium pintaría solo una y la prueba no sabría cuál.
     */
    public static Map<String, String> caja(String html, String nombre) {
        return caja(html, "", nombre);
    }

    /** Lo mismo, en las reglas {@code @page} con ese selector. */
    public static Map<String, String> caja(String html, String selector, String nombre) {
        Map<String, String> encontrada = null;
        for (String pagina : paginas(html, selector)) {
            Matcher caja = Pattern.compile("@" + Pattern.quote(nombre) + "\\s*\\{").matcher(pagina);
            while (caja.find()) {
                if (encontrada != null) {
                    throw new AssertionError("la caja @" + nombre + " está dos veces");
                }
                encontrada = declaraciones(pagina.substring(caja.end(), cierre(pagina, caja.end())));
            }
        }

        return encontrada == null ? Map.of() : encontrada;
    }

    /** Dónde está la llave que cierra la que se abrió justo antes de {@code desde}. */
    private static int cierre(String css, int desde) {
        int abiertas = 1;
        for (int i = desde; i < css.length(); i++) {
            char c = css.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == '\'' || c == '"') {
                i = finDeCadena(css, i);
            } else if (c == '/' && i + 1 < css.length() && css.charAt(i + 1) == '*') {
                i = css.indexOf("*/", i + 2) + 1;
            } else if (c == '{') {
                abiertas++;
            } else if (c == '}' && --abiertas == 0) {
                return i;
            }
        }
        throw new AssertionError("una llave sin cerrar en el CSS");
    }

    private static int finDeCadena(String css, int inicio) {
        char comilla = css.charAt(inicio);
        for (int i = inicio + 1; i < css.length(); i++) {
            if (css.charAt(i) == '\\') {
                i++;
            } else if (css.charAt(i) == comilla) {
                return i;
            }
        }
        throw new AssertionError("una cadena sin cerrar en el CSS");
    }

    private static Map<String, String> declaraciones(String cuerpo) {
        Map<String, String> declaraciones = new LinkedHashMap<>();
        int inicio = 0;
        for (int i = 0; i <= cuerpo.length(); i++) {
            char c = i < cuerpo.length() ? cuerpo.charAt(i) : ';';
            if (c == '\\') {
                i++;
            } else if (c == '\'' || c == '"') {
                i = finDeCadena(cuerpo, i);
            } else if (c == ';') {
                String declaracion = cuerpo.substring(inicio, i).strip();
                if (!declaracion.isEmpty()) {
                    int dos = declaracion.indexOf(':');
                    declaraciones.put(declaracion.substring(0, dos).strip(),
                            sinEscapes(declaracion.substring(dos + 1).strip()));
                }
                inicio = i + 1;
            }
        }

        return declaraciones;
    }

    /** Deshace los escapes de CSS: {@code \B7 } es «·» y {@code \ } un espacio. */
    private static String sinEscapes(String valor) {
        return Pattern.compile("\\\\(?:([0-9A-Fa-f]{1,6}) ?|(.))").matcher(valor).replaceAll(escape -> Matcher
                .quoteReplacement(escape.group(1) != null
                        ? Character.toString(Integer.parseInt(escape.group(1), 16))
                        : escape.group(2)));
    }
}

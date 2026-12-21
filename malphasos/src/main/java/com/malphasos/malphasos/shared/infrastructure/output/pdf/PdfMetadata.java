package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.json.JsonMapper;

/**
 * Las propiedades que lleva un PDF de MalphasOS (2026-12-20): «Autor», la empresa que presta el servicio, como pidió
 * el usuario; «Creador», {@code MalphasOS <versión>}; y «Productor», {@code MalphasOS (Chromium)}. Hasta ese día
 * «Creador» era la cadena del navegador de Gotenberg, que publicaba el sistema del servidor.
 *
 * <p>Van escritas en la propia página, como {@code <meta name="author">} y {@code <meta name="generator">} en su
 * {@code <head>}, y se leen de ahí al convertir: así la huella de un PDF guardado, que es la de su HTML, ya las cubre
 * (ver {@code StoredReportPdfAdapter}), y las firmas de {@link GotenbergPdfConverter} no cambian. Chromium no las lee
 * por sí solo: se mandan a Gotenberg en el campo {@code metadata}, que las escribe con ExifTool.
 *
 * <p>El nombre de la empresa lo escribe un administrador y viaja a otro programa: por eso se le quitan los caracteres
 * de control, se juntan los blancos, se corta y el JSON lo escribe el serializador, nunca una concatenación.
 *
 * @param autor el nombre de la empresa, o {@code null} si no hay: el PDF sale sin «Autor», no con uno vacío
 * @param creador lo que dice {@code <meta name="generator">}
 */
public record PdfMetadata(String autor, String creador) {

    /** Lo que se dice en «Productor»: quién escribió el PDF de verdad. */
    public static final String PRODUCTOR = "MalphasOS (Chromium)";

    /** El largo máximo de cada propiedad, en caracteres. */
    static final int LARGO_MAXIMO = 200;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final Pattern CABEZA =
            Pattern.compile("<head\\b[^>]*>(.*?)</head\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern META = Pattern.compile("<meta\\b([^>]*)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATRIBUTO = Pattern.compile(
            "([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");
    /** Los blancos que separan palabras, también el salto de línea y el tabulador: se juntan en un espacio. */
    private static final Pattern BLANCOS = Pattern.compile("[\\s\\u00A0\\u2028\\u2029]+");
    /** Los caracteres de control que quedan tras juntar los blancos: se quitan. */
    private static final Pattern CONTROL = Pattern.compile("\\p{Cc}");

    /**
     * Las propiedades que dice el {@code <head>} de la página. Sin {@code <meta name="generator">} no hay ninguna y
     * el PDF sale como lo deja Chromium: así se convierte igual que antes una página que no las declara.
     */
    public static Optional<PdfMetadata> fromHtml(String html) {
        if (html == null) {
            return Optional.empty();
        }
        Matcher cabeza = CABEZA.matcher(html);
        if (!cabeza.find()) {
            return Optional.empty();
        }
        Map<String, String> metas = new LinkedHashMap<>();
        Matcher meta = META.matcher(cabeza.group(1));
        while (meta.find()) {
            Map<String, String> atributos = atributos(meta.group(1));
            String nombre = atributos.get("name");
            if (nombre != null && atributos.containsKey("content")) {
                metas.putIfAbsent(nombre.toLowerCase(Locale.ROOT), atributos.get("content"));
            }
        }
        String creador = limpio(metas.get("generator"));
        if (creador == null) {
            return Optional.empty();
        }

        return Optional.of(new PdfMetadata(limpio(metas.get("author")), creador));
    }

    private static Map<String, String> atributos(String etiqueta) {
        Map<String, String> atributos = new LinkedHashMap<>();
        Matcher atributo = ATRIBUTO.matcher(etiqueta);
        while (atributo.find()) {
            String valor = atributo.group(2) != null ? atributo.group(2) : atributo.group(3);
            atributos.putIfAbsent(atributo.group(1).toLowerCase(Locale.ROOT), valor);
        }

        return atributos;
    }

    /** Sin entidades, sin control, con los blancos juntos y cortado; {@code null} si no queda nada. */
    static String limpio(String valor) {
        if (valor == null) {
            return null;
        }
        String texto = HtmlUtils.htmlUnescape(valor);
        texto = BLANCOS.matcher(texto).replaceAll(" ");
        texto = CONTROL.matcher(texto).replaceAll("");
        texto = BLANCOS.matcher(texto).replaceAll(" ").strip();
        if (texto.isEmpty()) {
            return null;
        }
        if (texto.codePointCount(0, texto.length()) > LARGO_MAXIMO) {
            texto = texto.substring(0, texto.offsetByCodePoints(0, LARGO_MAXIMO)).strip();
        }

        return texto;
    }

    /** El JSON del campo {@code metadata} de Gotenberg: {@code Author} solo si hay, {@code Creator} y {@code Producer}. */
    public String toJson() {
        Map<String, String> propiedades = new LinkedHashMap<>();
        if (autor != null) {
            propiedades.put("Author", autor);
        }
        propiedades.put("Creator", creador);
        propiedades.put("Producer", PRODUCTOR);

        return JSON.writeValueAsString(propiedades);
    }
}

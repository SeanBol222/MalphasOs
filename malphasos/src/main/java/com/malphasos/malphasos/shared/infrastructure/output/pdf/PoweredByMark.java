package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * La marca «Powered by MalphasOS 2.1.0» que lleva abajo a la derecha cada página de los cinco documentos en PDF
 * (2026-12-20, pedida por el usuario): el logotipo de MalphasOS y la versión que corre, completa.
 *
 * <p>Es un SVG con texto de verdad y con Archivo dentro, compuesto una vez al arrancar: la versión cambia en cada
 * entrega, así que una imagen fija no sirve. Va en un SVG y no como texto del pie porque una cadena tras una imagen
 * en la misma caja del margen queda unos 3 px más abajo que el logotipo, y un elemento fijo no baja al margen de la
 * página. El texto va anclado a la derecha y el ancho es una cota superior del real: lo que sobra queda en blanco a
 * la izquierda y nada se recorta.
 *
 * <p>Los tamaños y colores son los del manual de marca: el logotipo a 25 mm de ancho, su mínimo impreso, Archivo 700
 * con interletrado −0,01em, «Malphas» en {@code #201e1d} y «OS» en {@code #ec3013}, sin la bajada, que se omite por
 * debajo de 180 px; «Powered by» y la versión en 11 px y {@code #605d5d}, como el resto del pie.
 *
 * <p>La versión sale de {@code pom.xml} ({@code app.version: '@project.version@'}). Si no tiene forma {@code N.N.N}
 * la aplicación no arranca: es preferible a imprimir {@code @project.version@} en el documento de un cliente, y
 * además la versión entra sin escapar en un SVG y en un {@code url('…')} de CSS.
 */
@Component
public class PoweredByMark {

    /**
     * El alto de la marca, en píxeles CSS: cabe en el pie más bajo, el de 28 px de los documentos apaisados. Es 20 y no
     * 16 (2026-12-20, segunda vuelta): a 16 px los ascendentes de la «l» y la «h» se recortaban un cuarto de píxel, y
     * con 20 la línea de base, en {@code y = 14}, cae 4 px bajo el centro, que es la de un texto de 11 px o de 9 pt
     * centrado en el mismo renglón.
     */
    public static final int ALTO = 20;

    private static final Pattern VERSION = Pattern.compile("\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}");

    private final String version;
    private final int ancho;
    private final String dataUri;

    public PoweredByMark(@Value("${app.version}") String version) {
        if (version == null || !VERSION.matcher(version).matches()) {
            throw new IllegalStateException("La versión de la aplicación (app.version) debe tener la forma N.N.N y"
                    + " llegó «" + version + "». Sale de pom.xml al construir con Maven, que sustituye"
                    + " @project.version@ en application.yaml: construye el servidor con ./mvnw.");
        }
        this.version = version;
        this.ancho = anchoPara(version);
        this.dataUri = "data:image/svg+xml;base64,"
                + Base64.getEncoder().encodeToString(svg(version, ancho).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Una cota superior del ancho de la marca, en píxeles: lo fijo («Powered by MalphasOS» y los dos espacios) mide
     * menos de 164, cada cifra de la versión menos de 6,31 y cada punto menos de 3,06, medidos con Archivo en
     * Chromium. Se cuenta en centésimas enteras para que el redondeo hacia arriba no dependa de la coma flotante, y
     * se dejan 2 de holgura.
     */
    static int anchoPara(String version) {
        long cifras = version.chars().filter(c -> c >= '0' && c <= '9').count();
        long puntos = version.chars().filter(c -> c == '.').count();
        long centesimas = 16_400 + 631 * cifras + 306 * puntos;

        return (int) ((centesimas + 99) / 100) + 2;
    }

    private static String svg(String version, int ancho) {
        return "<svg xmlns='http://www.w3.org/2000/svg' width='" + ancho + "' height='" + ALTO + "' viewBox='0 0 "
                + ancho + " " + ALTO + "'>"
                + "<style>@font-face{font-family:'M';font-weight:100 900;src:url(" + PdfFonts.LATINA
                + ") format('woff2-variations')}</style>"
                + "<text x='" + ancho + "' y='14' text-anchor='end' font-family='M'>"
                + "<tspan font-size='11' fill='#605d5d'>Powered by</tspan>"
                + "<tspan dx='5' font-size='17.7' font-weight='700' letter-spacing='-0.177' fill='#201e1d'>Malphas</tspan>"
                + "<tspan font-size='17.7' font-weight='700' letter-spacing='-0.177' fill='#ec3013'>OS</tspan>"
                + "<tspan dx='5' font-size='11' fill='#605d5d'>" + version + "</tspan>"
                + "</text></svg>";
    }

    /** La versión que corre, «2.1.0». */
    public String version() {
        return version;
    }

    /** Lo que la marca dice, como texto: «Powered by MalphasOS 2.1.0». */
    public String texto() {
        return "Powered by MalphasOS " + version;
    }

    /** Quién hizo el documento: «MalphasOS 2.1.0». */
    public String creador() {
        return "MalphasOS " + version;
    }

    /** La marca como {@code data:image/svg+xml;base64,…}: sin comillas ni paréntesis, va dentro de {@code url('…')}. */
    public String dataUri() {
        return dataUri;
    }

    /** El ancho de la marca, en píxeles CSS. */
    public int ancho() {
        return ancho;
    }
}

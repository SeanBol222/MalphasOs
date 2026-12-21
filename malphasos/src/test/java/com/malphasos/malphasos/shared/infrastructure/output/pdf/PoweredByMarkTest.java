package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * La marca «Powered by MalphasOS» de los PDF (2026-12-20): qué versión acepta, qué dice y cómo se dibuja. Que salga
 * en cada documento lo prueban los renderizadores, y que se vea entera en el PDF, las pruebas con Gotenberg.
 */
class PoweredByMarkTest {

    private static final String PREFIJO = "data:image/svg+xml;base64,";

    /** El SVG que va dentro del {@code data:}, tal cual. */
    private static String svg(PoweredByMark marca) {
        assertThat(marca.dataUri()).startsWith(PREFIJO);

        return new String(Base64.getDecoder().decode(marca.dataUri().substring(PREFIJO.length())),
                StandardCharsets.UTF_8);
    }

    /** El SVG leído como XML: si no está bien formado, falla aquí. */
    private static Element raiz(PoweredByMark marca) throws Exception {
        DocumentBuilderFactory fabrica = DocumentBuilderFactory.newInstance();
        fabrica.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        fabrica.setNamespaceAware(true);
        Document documento = fabrica.newDocumentBuilder()
                .parse(new ByteArrayInputStream(svg(marca).getBytes(StandardCharsets.UTF_8)));

        return documento.getDocumentElement();
    }

    private static List<Element> tspans(Element raiz) {
        NodeList lista = raiz.getElementsByTagNameNS("http://www.w3.org/2000/svg", "tspan");
        List<Element> tspans = new ArrayList<>();
        for (int i = 0; i < lista.getLength(); i++) {
            tspans.add((Element) lista.item(i));
        }

        return tspans;
    }

    @Nested
    @DisplayName("R1 · la versión tiene forma N.N.N, o la aplicación no arranca")
    class LaVersion {

        @ParameterizedTest(name = "«{0}» vale")
        @ValueSource(strings = {"2.1.0", "12.10.3", "999.999.999", "0.0.0", "1.1.1"})
        void valen(String version) {
            assertThat(new PoweredByMark(version).version()).isEqualTo(version);
        }

        @ParameterizedTest(name = "«{0}» no vale")
        @ValueSource(strings = {"@project.version@", "", "2.1", "2.1.0-SNAPSHOT", "2.1.0 ", " 2.1.0", "v2.1.0",
                "2.1.0'/>", "1000.0.0", "2.1.0.0", "2.1.0\n", "2..0", "a.b.c", "٢.١.٠", "2.1.0)", "2.1.0'"})
        void noValen(String version) {
            assertThatThrownBy(() -> new PoweredByMark(version))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("«" + version + "»")
                    .hasMessageContaining("Maven");
        }

        @ParameterizedTest(name = "sin versión no vale")
        @NullSource
        void sinVersion(String version) {
            assertThatThrownBy(() -> new PoweredByMark(version))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("«null»");
        }
    }

    @Nested
    @DisplayName("R2 · lo que dice y cómo se dibuja")
    class LoQueDice {

        @Test
        @DisplayName("el texto y el creador llevan la versión completa")
        void textos() {
            PoweredByMark marca = new PoweredByMark("2.1.0");

            assertThat(marca.texto()).isEqualTo("Powered by MalphasOS 2.1.0");
            assertThat(marca.creador()).isEqualTo("MalphasOS 2.1.0");
            assertThat(marca.version()).isEqualTo("2.1.0");
        }

        @Test
        @DisplayName("el data: URI es base64 sin comillas ni paréntesis, porque va dentro de url('…') en el CSS")
        void elDataUri() {
            for (String version : List.of("2.1.0", "12.10.3", "999.999.999")) {
                assertThat(new PoweredByMark(version).dataUri()).matches("data:image/svg\\+xml;base64,[A-Za-z0-9+/]+=*")
                        .doesNotContain("'", "\"", "(", ")", " ");
            }
        }

        @Test
        @DisplayName("el SVG es XML bien formado, del alto y el ancho de la marca, y lleva la versión exactamente una vez")
        void elSvg() throws Exception {
            PoweredByMark marca = new PoweredByMark("12.10.3");
            Element raiz = raiz(marca);

            assertThat(raiz.getLocalName()).isEqualTo("svg");
            assertThat(raiz.getAttribute("width")).isEqualTo(String.valueOf(marca.ancho()));
            // C4 · 20 px de alto: a 16 los ascendentes de la «l» y la «h» se recortaban.
            assertThat(raiz.getAttribute("height")).isEqualTo("20");
            assertThat(raiz.getAttribute("viewBox")).isEqualTo("0 0 " + marca.ancho() + " 20");
            assertThat(PoweredByMark.ALTO).isEqualTo(20);
            // La fuente en base64 no tiene puntos: la versión solo puede estar en su tspan.
            assertThat(svg(marca).split("12\\.10\\.3", -1)).hasSize(2);
        }

        @Test
        @DisplayName("el texto va anclado a la derecha, en el borde: lo que sobra queda en blanco a la izquierda")
        void anclado() throws Exception {
            PoweredByMark marca = new PoweredByMark("2.1.0");
            Element texto = (Element) raiz(marca).getElementsByTagNameNS("http://www.w3.org/2000/svg", "text").item(0);

            assertThat(texto.getAttribute("text-anchor")).isEqualTo("end");
            assertThat(texto.getAttribute("x")).isEqualTo(String.valueOf(marca.ancho()));
            // C4 · la línea de base 4 px bajo el centro: la de un texto de 11 px centrado en el renglón.
            assertThat(texto.getAttribute("y")).isEqualTo("14");
            assertThat(texto.getAttribute("font-family")).isEqualTo("M");
            // Ningún blanco entre los tspan: Chromium lo pintaría como un espacio.
            NodeList hijos = texto.getChildNodes();
            for (int i = 0; i < hijos.getLength(); i++) {
                assertThat(hijos.item(i).getNodeType()).isEqualTo(Node.ELEMENT_NODE);
            }
        }

        @Test
        @DisplayName("los tamaños y colores del manual de marca: «Malphas» y «OS» en Archivo 700 a 17,7 px, el resto en 11 px gris")
        void losDelManual() throws Exception {
            List<Element> partes = tspans(raiz(new PoweredByMark("2.1.0")));

            assertThat(partes).extracting(Node::getTextContent).containsExactly("Powered by", "Malphas", "OS", "2.1.0");

            Element powered = partes.get(0);
            assertThat(powered.getAttribute("font-size")).isEqualTo("11");
            assertThat(powered.getAttribute("fill")).isEqualTo("#605d5d");
            assertThat(powered.getAttribute("font-weight")).isEmpty();

            Element malphas = partes.get(1);
            assertThat(malphas.getAttribute("dx")).isEqualTo("5");
            assertThat(malphas.getAttribute("font-size")).isEqualTo("17.7");
            assertThat(malphas.getAttribute("font-weight")).isEqualTo("700");
            assertThat(malphas.getAttribute("letter-spacing")).isEqualTo("-0.177");
            assertThat(malphas.getAttribute("fill")).isEqualTo("#201e1d");

            Element os = partes.get(2);
            assertThat(os.getAttribute("dx")).isEmpty();
            assertThat(os.getAttribute("font-size")).isEqualTo("17.7");
            assertThat(os.getAttribute("font-weight")).isEqualTo("700");
            assertThat(os.getAttribute("letter-spacing")).isEqualTo("-0.177");
            assertThat(os.getAttribute("fill")).isEqualTo("#ec3013");

            Element version = partes.get(3);
            assertThat(version.getAttribute("dx")).isEqualTo("5");
            assertThat(version.getAttribute("font-size")).isEqualTo("11");
            assertThat(version.getAttribute("fill")).isEqualTo("#605d5d");
        }

        @Test
        @DisplayName("Archivo va dentro del SVG: una imagen no ve las fuentes de la página que la usa")
        void laFuenteDentro() throws Exception {
            Element raiz = raiz(new PoweredByMark("2.1.0"));
            String estilo = raiz.getElementsByTagNameNS("http://www.w3.org/2000/svg", "style").item(0).getTextContent();

            assertThat(estilo).isEqualTo("@font-face{font-family:'M';font-weight:100 900;src:url(" + PdfFonts.LATINA
                    + ") format('woff2-variations')}");
            assertThat(PdfFonts.LATINA).startsWith("data:font/woff2;base64,");
        }
    }

    @Nested
    @DisplayName("R3 · el ancho es una cota superior del real, para que nada se recorte")
    class ElAncho {

        @ParameterizedTest(name = "«{0}» mide {1} px")
        @CsvSource({"2.1.0, 192", "12.10.3, 204", "999.999.999, 229", "1.1.1, 192", "0.0.0, 192", "10.0.0, 198",
                "100.100.100, 229"})
        void cuanto(String version, int ancho) {
            assertThat(new PoweredByMark(version).ancho()).isEqualTo(ancho);
        }
    }
}

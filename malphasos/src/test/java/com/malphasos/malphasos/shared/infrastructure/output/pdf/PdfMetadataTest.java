package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * Las propiedades del PDF que la página declara en su {@code <head>} (2026-12-20): qué se lee, cómo se limpia el
 * nombre de la empresa, que lo escribe un administrador, y el JSON que va a Gotenberg. Que Gotenberg las escriba lo
 * prueba {@link GotenbergPdfConverterTest}.
 */
class PdfMetadataTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Una página con esas etiquetas en la cabeza, como las deja Thymeleaf. */
    private static String pagina(String cabeza) {
        return "<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\" /><title>Informe técnico N.º 1</title>"
                + cabeza + "<style>body{margin:0}</style></head><body><header>x</header><p>hola</p></body></html>";
    }

    private static String con(String autor) {
        return pagina("<meta name=\"author\" content=\"" + autor + "\" />"
                + "<meta name=\"generator\" content=\"MalphasOS 9.8.7\" />");
    }

    private static String autor(String html) {
        return PdfMetadata.fromHtml(html).orElseThrow().autor();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> leido(String json) {
        return JSON.readValue(json, LinkedHashMap.class);
    }

    @Nested
    @DisplayName("R10 · lo que se lee del <head>")
    class LoQueSeLee {

        @Test
        @DisplayName("el autor y el creador, de sus dos <meta>")
        void losDos() {
            assertThat(PdfMetadata.fromHtml(con("Servicios de Ejemplo S.A.S.")))
                    .contains(new PdfMetadata("Servicios de Ejemplo S.A.S.", "MalphasOS 9.8.7"));
        }

        @Test
        @DisplayName("deshace las entidades: tildes, ñ, «», &, comillas dobles y apóstrofo")
        void lasEntidades() {
            assertThat(autor(con("Compañía «Biomédica» Ñandú"))).isEqualTo("Compañía «Biomédica» Ñandú");
            assertThat(autor(con("Compa&ntilde;&iacute;a &laquo;B&raquo;"))).isEqualTo("Compañía «B»");
            assertThat(autor(con("Pérez &amp; Hijos"))).isEqualTo("Pérez & Hijos");
            assertThat(autor(con("El &quot;Mejor&quot; Servicio"))).isEqualTo("El \"Mejor\" Servicio");
            assertThat(autor(con("O&#39;Brien &#x27;y&#x27; Cía"))).isEqualTo("O'Brien 'y' Cía");
            assertThat(autor(con("&lt;b&gt;negrita&lt;/b&gt;"))).isEqualTo("<b>negrita</b>");
        }

        @Test
        @DisplayName("quita los caracteres de control y junta los blancos: un salto de línea o un tabulador son un espacio")
        void losBlancosYElControl() {
            assertThat(autor(con("Servicios\nBiomédicos\t\tS.A.S."))).isEqualTo("Servicios Biomédicos S.A.S.");
            assertThat(autor(con("Servicios&#10;Biomédicos&#13;&#10;S.A.S."))).isEqualTo("Servicios Biomédicos S.A.S.");
            assertThat(autor(con("  Servicios   de\u00A0Ejemplo  "))).isEqualTo("Servicios de Ejemplo");
            assertThat(autor(con("Servi\u0000cios\u0007 de\u001b Ejemplo\u007f"))).isEqualTo("Servicios de Ejemplo");
            assertThat(autor(con("Servi&#0;cios &#7;de &#127;Ejemplo"))).isEqualTo("Servicios de Ejemplo");
            assertThat(autor(con("Una\u2028Dos"))).isEqualTo("Una Dos");
        }

        @Test
        @DisplayName("corta a 200 caracteres un nombre de 300, sin partir una letra fuera del plano básico")
        void corta() {
            assertThat(autor(con("a".repeat(300)))).isEqualTo("a".repeat(200));
            assertThat(autor(con("a".repeat(199) + "😀😀"))).isEqualTo("a".repeat(199) + "😀");
            assertThat(autor(con("ñ".repeat(200)))).isEqualTo("ñ".repeat(200));
            String creador = PdfMetadata.fromHtml(pagina("<meta name=\"generator\" content=\"" + "g".repeat(300)
                    + "\" />")).orElseThrow().creador();
            assertThat(creador).hasSize(200);
        }

        @Test
        @DisplayName("las etiquetas, en cualquier orden, con comillas simples o en mayúsculas")
        void laForma() {
            assertThat(PdfMetadata.fromHtml(pagina("<META NAME='generator' CONTENT='MalphasOS 1.2.3'>"
                    + "<meta content=\"Empresa\" name=\"Author\">")))
                    .contains(new PdfMetadata("Empresa", "MalphasOS 1.2.3"));
        }

        @Test
        @DisplayName("solo las del <head>: unas <meta> en el cuerpo no cuentan")
        void soloLaCabeza() {
            String html = "<html><head><title>t</title></head><body><meta name=\"generator\" content=\"X\" />"
                    + "<meta name=\"author\" content=\"Y\" /></body></html>";

            assertThat(PdfMetadata.fromHtml(html)).isEmpty();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"<p>hola</p>", "<html><body><p>hola</p></body></html>",
                "<html><head><title>t</title></head><body></body></html>",
                "<html><head><meta name=\"author\" content=\"Empresa\" /></head><body></body></html>",
                "<html><head><meta name=\"generator\" content=\"   \" /></head><body></body></html>",
                "<html><head><meta name=\"generator\" /></head><body></body></html>",
                "<html><header><meta name=\"generator\" content=\"X\" /></header></html>"})
        @DisplayName("sin <head>, sin metas o sin creador, ninguna: el convertidor no manda el campo")
        void ninguna(String html) {
            assertThat(PdfMetadata.fromHtml(html)).isEmpty();
        }

        @Test
        @DisplayName("sin HTML, ninguna")
        void sinHtml() {
            assertThat(PdfMetadata.fromHtml(null)).isEmpty();
        }
    }

    @Nested
    @DisplayName("R11 · sin empresa, el PDF sale sin «Autor», no con uno vacío")
    class SinAutor {

        @ParameterizedTest(name = "«{0}»")
        @ValueSource(strings = {"", "   ", "\n\t", "&#10;", "\u0000"})
        @DisplayName("un autor vacío o solo de blancos no es un autor")
        void vacio(String autor) {
            PdfMetadata metadatos = PdfMetadata.fromHtml(con(autor)).orElseThrow();

            assertThat(metadatos.autor()).isNull();
            assertThat(leido(metadatos.toJson())).doesNotContainKey("Author");
        }

        @Test
        @DisplayName("sin la etiqueta del autor, o sin su contenido, tampoco")
        void sinEtiqueta() {
            assertThat(PdfMetadata.fromHtml(pagina("<meta name=\"generator\" content=\"MalphasOS 9.8.7\" />")))
                    .contains(new PdfMetadata(null, "MalphasOS 9.8.7"));
            assertThat(PdfMetadata.fromHtml(pagina("<meta name=\"author\" />"
                    + "<meta name=\"generator\" content=\"MalphasOS 9.8.7\" />")))
                    .contains(new PdfMetadata(null, "MalphasOS 9.8.7"));
        }
    }

    @Nested
    @DisplayName("R12 · el JSON del campo metadata")
    class ElJson {

        @Test
        @DisplayName("Author, Creator y Producer, en ese orden; el productor es MalphasOS (Chromium)")
        void lasClaves() {
            String json = new PdfMetadata("Servicios de Ejemplo S.A.S.", "MalphasOS 9.8.7").toJson();

            assertThat(leido(json)).containsExactly(Map.entry("Author", "Servicios de Ejemplo S.A.S."),
                    Map.entry("Creator", "MalphasOS 9.8.7"), Map.entry("Producer", "MalphasOS (Chromium)"));
            assertThat(PdfMetadata.PRODUCTOR).isEqualTo("MalphasOS (Chromium)");
        }

        @Test
        @DisplayName("sin autor, solo Creator y Producer")
        void sinAutor() {
            assertThat(leido(new PdfMetadata(null, "MalphasOS 9.8.7").toJson()).keySet())
                    .containsExactly("Creator", "Producer");
        }

        @Test
        @DisplayName("un nombre con comillas, barra invertida, llaves y tildes da un JSON válido que dice lo mismo")
        void escapado() {
            for (String nombre : List.of("El \"Mejor\" \\ Servicio", "\",\"Producer\":\"otro", "{}[]:,",
                    "Compañía «Ñandú» & Hijos", "O'Brien")) {
                String json = PdfMetadata.fromHtml(con(org.springframework.web.util.HtmlUtils.htmlEscape(nombre)))
                        .orElseThrow().toJson();

                assertThat(leido(json)).as(nombre).containsEntry("Author", nombre)
                        .containsEntry("Producer", "MalphasOS (Chromium)").hasSize(3);
            }
        }
    }
}

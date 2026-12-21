package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.TimeZone;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Las propiedades del PDF que la página declara en su {@code <head>} (2026-12-20): qué se lee, cómo se limpia el
 * nombre de la empresa, que lo escribe un administrador, y cómo se escriben en el PDF. Que salgan así en un PDF de
 * Chromium de verdad lo prueba {@link GotenbergPdfConverterTest}.
 */
class PdfMetadataTest {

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

    /** El 2026-12-20 a las 09:30 en Bogotá: las fechas que tiene que conservar. */
    private static final Calendar CREADO = fecha(9);
    private static final Calendar MODIFICADO = fecha(10);

    private static Calendar fecha(int hora) {
        Calendar fecha = new GregorianCalendar(TimeZone.getTimeZone("America/Bogota"));
        fecha.clear();
        fecha.set(2026, Calendar.DECEMBER, 20, hora, 30, 0);
        return fecha;
    }

    /**
     * Un PDF 1.4 de dos páginas con las propiedades que deja Chromium: el título de la página, sus fechas, la cadena
     * del navegador como creador y Skia como productor, y ningún autor.
     */
    static byte[] comoElDeChromium() {
        try (PDDocument documento = new PDDocument()) {
            for (String texto : List.of("Primera hoja del informe", "Segunda hoja del informe")) {
                PDPage hoja = new PDPage();
                documento.addPage(hoja);
                try (PDPageContentStream contenido = new PDPageContentStream(documento, hoja)) {
                    contenido.beginText();
                    contenido.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    contenido.newLineAtOffset(72, 700);
                    contenido.showText(texto);
                    contenido.endText();
                }
            }
            PDDocumentInformation propiedades = documento.getDocumentInformation();
            propiedades.setTitle("Informe técnico N.º 1");
            propiedades.setCreator("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 HeadlessChrome/140.0.0.0");
            propiedades.setProducer("Skia/PDF m140");
            propiedades.setCreationDate(CREADO);
            propiedades.setModificationDate(MODIFICADO);
            ByteArrayOutputStream salida = new ByteArrayOutputStream();
            // PDF 1.4 sin flujos de objetos, como lo deja Chromium.
            documento.save(salida, org.apache.pdfbox.pdfwriter.compress.CompressParameters.NO_COMPRESSION);
            return salida.toByteArray();
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    private static PDDocumentInformation propiedades(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            return documento.getDocumentInformation();
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    private static String texto(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            return documento.getNumberOfPages() + "|" + new PDFTextStripper().getText(documento);
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    /** Cuántas veces sale ese texto en los bytes del archivo. */
    static int veces(byte[] pdf, String texto) {
        return new String(pdf, StandardCharsets.ISO_8859_1).split(java.util.regex.Pattern.quote(texto), -1).length - 1;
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
        @DisplayName("C9 · quita también los caracteres de formato: un cambio de dirección de escritura en medio no queda")
        void losDeFormato() {
            assertThat(autor(con("Servicios \u202Eacimédoib\u202C S.A.S."))).isEqualTo("Servicios acimédoib S.A.S.");
            assertThat(autor(con("Servi&#x202E;cios"))).isEqualTo("Servicios");
            assertThat(autor(con("Ejem\u200Bplo\uFEFF\u2066S.A.S.\u2069"))).isEqualTo("EjemploS.A.S.");
            assertThat(PdfMetadata.fromHtml(pagina("<meta name=\"generator\" content=\"Malphas\u200DOS 9.8.7\" />"))
                    .orElseThrow().creador()).isEqualTo("MalphasOS 9.8.7");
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
        @DisplayName("sin <head>, sin metas o sin creador, ninguna: el PDF sale como lo deja Chromium")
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
        @ValueSource(strings = {"", "   ", "\n\t", "&#10;", "\u0000", "\u200B", "\u202E \u200B"})
        @DisplayName("un autor vacío, solo de blancos o solo de caracteres de formato no es un autor")
        void vacio(String autor) {
            PdfMetadata metadatos = PdfMetadata.fromHtml(con(autor)).orElseThrow();

            assertThat(metadatos.autor()).isNull();
            byte[] sellado = metadatos.escribirEn(comoElDeChromium());
            // Ni siquiera la clave: un «Autor» vacío sale como un campo en blanco en la ventana de propiedades.
            assertThat(propiedades(sellado).getCOSObject().containsKey(COSName.AUTHOR)).isFalse();
            assertThat(veces(sellado, "/Author")).isZero();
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
    @DisplayName("R12 · escribirEn reescribe el PDF entero con sus propiedades")
    class EscribirEn {

        @Test
        @DisplayName("Autor, Creador y Productor; el título, las fechas, las páginas y el texto, como estaban")
        void lasPropiedades() {
            byte[] original = comoElDeChromium();
            byte[] sellado = new PdfMetadata("Servicios de Ejemplo S.A.S.", "MalphasOS 9.8.7").escribirEn(original);

            PDDocumentInformation propiedades = propiedades(sellado);
            assertThat(propiedades.getAuthor()).isEqualTo("Servicios de Ejemplo S.A.S.");
            assertThat(propiedades.getCreator()).isEqualTo("MalphasOS 9.8.7");
            assertThat(propiedades.getProducer()).isEqualTo("MalphasOS (Chromium)");
            assertThat(PdfMetadata.PRODUCTOR).isEqualTo("MalphasOS (Chromium)");
            assertThat(propiedades.getTitle()).isEqualTo("Informe técnico N.º 1");
            assertThat(propiedades.getCreationDate().getTimeInMillis()).isEqualTo(CREADO.getTimeInMillis());
            assertThat(propiedades.getModificationDate().getTimeInMillis()).isEqualTo(MODIFICADO.getTimeInMillis());
            assertThat(texto(sellado)).isEqualTo(texto(original)).startsWith("2|")
                    .contains("Primera hoja del informe", "Segunda hoja del informe");
        }

        @Test
        @DisplayName("un solo startxref y un solo %%EOF: no queda nada del creador ni del productor de antes")
        void reescritoEntero() {
            byte[] sellado = new PdfMetadata("Servicios de Ejemplo S.A.S.", "MalphasOS 9.8.7")
                    .escribirEn(comoElDeChromium());

            assertThat(veces(sellado, "startxref")).isEqualTo(1);
            assertThat(veces(sellado, "%%EOF")).isEqualTo(1);
            for (String rastro : List.of("HeadlessChrome", "Mozilla/5.0", "Skia", "X11", "Linux")) {
                assertThat(veces(sellado, rastro)).as(rastro).isZero();
            }
            // C2 · sin comprimir la estructura sigue siendo PDF 1.4, sin flujos de objetos.
            assertThat(new String(sellado, 0, 8, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-1.4");
            assertThat(veces(sellado, "/ObjStm")).isZero();
        }

        @Test
        @DisplayName("sin autor, no hay «Autor», y el creador y el productor sí")
        void sinAutor() {
            byte[] sellado = new PdfMetadata(null, "MalphasOS 9.8.7").escribirEn(comoElDeChromium());

            PDDocumentInformation propiedades = propiedades(sellado);
            assertThat(propiedades.getCOSObject().containsKey(COSName.AUTHOR)).isFalse();
            assertThat(propiedades.getCreator()).isEqualTo("MalphasOS 9.8.7");
            assertThat(propiedades.getProducer()).isEqualTo("MalphasOS (Chromium)");
            assertThat(propiedades.getTitle()).isEqualTo("Informe técnico N.º 1");
        }

        @Test
        @DisplayName("un nombre con tildes, ñ, «», &, comillas, apóstrofo, paréntesis y barra invertida dice lo mismo")
        void elNombreTalCual() {
            for (String nombre : List.of("Compañía «Ñandú» & Hijos S.A.S.", "El \"Mejor\" Servicio", "O'Brien",
                    "Servicios (Bogotá) ((S.A.S.)", "Barra \\ invertida )", "Ünïcödé — 😀")) {
                String limpio = PdfMetadata.fromHtml(con(org.springframework.web.util.HtmlUtils.htmlEscape(nombre)))
                        .orElseThrow().autor();
                byte[] sellado = new PdfMetadata(limpio, "MalphasOS 9.8.7").escribirEn(comoElDeChromium());

                assertThat(propiedades(sellado).getAuthor()).as(nombre).isEqualTo(nombre);
            }
        }

        @Test
        @DisplayName("C3 · si los bytes no son un PDF que se pueda abrir, falla: no se entrega sin sellar")
        void noEsUnPdf() {
            PdfMetadata metadatos = new PdfMetadata("Empresa", "MalphasOS 9.8.7");

            for (byte[] roto : List.of(new byte[0], "%PDF-1.4 no es un PDF".getBytes(StandardCharsets.US_ASCII),
                    "<html></html>".getBytes(StandardCharsets.US_ASCII))) {
                assertThatThrownBy(() -> metadatos.escribirEn(roto))
                        .isInstanceOf(PdfConverterUnavailableException.class).hasCauseInstanceOf(IOException.class);
            }
            assertThatThrownBy(() -> metadatos.escribirEn(null)).isInstanceOf(PdfConverterUnavailableException.class);
        }
    }
}

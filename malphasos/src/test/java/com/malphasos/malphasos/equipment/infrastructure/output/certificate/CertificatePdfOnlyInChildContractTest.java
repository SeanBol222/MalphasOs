package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * PDFBox no abre nunca un PDF subido dentro del proceso de la aplicación (decisión D15, 2026-12-19): solo el hijo de
 * vida corta. Esta prueba lee el código fuente del módulo de equipos y falla si algo fuera del hijo abre o analiza un
 * PDF —{@code Loader.loadPDF}, un {@code PDFParser} o {@code PDDocument.load}—, que es como volvería la lectura dentro
 * del proceso sin que ninguna otra prueba lo notara.
 */
class CertificatePdfOnlyInChildContractTest {

    private static final Path EQUIPOS = Path.of("src/main/java/com/malphasos/malphasos/equipment");
    private static final Pattern ABRE_UN_PDF = Pattern.compile(
            "Loader\\s*\\.\\s*loadPDF|\\bPDFParser\\b|PDDocument\\s*\\.\\s*load\\b|\\bCOSParser\\b|pdfbox\\.Loader");

    @Test
    @DisplayName("en el módulo de equipos solo el hijo de la revisión abre un PDF con PDFBox")
    void soloElHijoAbreUnPdf() throws IOException {
        List<String> abren;
        try (Stream<Path> archivos = Files.walk(EQUIPOS)) {
            abren = archivos.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> {
                        try {
                            return ABRE_UN_PDF.matcher(Files.readString(p)).find();
                        } catch (IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .map(p -> p.getFileName().toString())
                    .toList();
        }

        assertThat(abren).containsExactly("CertificateInspectionChild.java");
    }
}

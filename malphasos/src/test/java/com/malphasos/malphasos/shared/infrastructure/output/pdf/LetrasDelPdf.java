package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/**
 * Dónde escribió Chromium cada letra de una página del PDF, en píxeles CSS desde la esquina de arriba a la izquierda
 * (2026-12-20): para saber si la marca «Powered by MalphasOS» sale una vez en cada página y si el pie se pisa con
 * ella. Un texto recortado sigue en el PDF —el recorte es una máscara, no borra las letras—, así que lo que se
 * comprueba es dónde están, no solo que estén.
 */
public final class LetrasDelPdf {

    /** De puntos del PDF a píxeles CSS. */
    private static final double PX = 4.0 / 3.0;

    private LetrasDelPdf() {
    }

    /** Una letra: dónde empieza, cuánto avanza y la línea de base, en píxeles CSS. */
    public record Letra(String texto, double x, double ancho, double base) {

        public double fin() {
            return x + ancho;
        }
    }

    /** Lo que ocupa un texto en la página: de dónde a dónde va y en cuántas líneas distintas. */
    public record Caja(double desde, double hasta, int lineas, double base) {
    }

    /** Las letras de la página, contada desde 1, en el orden en que se escribieron, sin los blancos. */
    public static List<Letra> de(byte[] pdf, int pagina) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            List<Letra> letras = new ArrayList<>();
            PDFTextStripper lector = new PDFTextStripper() {
                @Override
                protected void processTextPosition(TextPosition letra) {
                    if (letra.getUnicode() != null && !letra.getUnicode().isBlank()) {
                        letras.add(new Letra(letra.getUnicode(), letra.getXDirAdj() * PX,
                                letra.getWidthDirAdj() * PX, letra.getYDirAdj() * PX));
                    }
                }
            };
            lector.setStartPage(pagina);
            lector.setEndPage(pagina);
            lector.getText(documento);

            return letras;
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    /** Las páginas del PDF. */
    public static int paginas(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            return documento.getNumberOfPages();
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }

    /** Cuántas veces está el texto en la página, sin mirar los blancos. */
    public static int veces(byte[] pdf, int pagina, String texto) {
        String todo = unidas(de(pdf, pagina));
        String buscado = texto.replaceAll("\\s+", "");
        int veces = 0;
        for (int desde = todo.indexOf(buscado); desde >= 0; desde = todo.indexOf(buscado, desde + 1)) {
            veces++;
        }

        return veces;
    }

    /** Lo que ocupa la primera vez que está el texto en la página, sin mirar los blancos; vacío si no está. */
    public static Optional<Caja> caja(byte[] pdf, int pagina, String texto) {
        List<Letra> letras = de(pdf, pagina);
        String buscado = texto.replaceAll("\\s+", "");
        StringBuilder todo = new StringBuilder();
        List<Integer> deQueLetra = new ArrayList<>();
        for (int i = 0; i < letras.size(); i++) {
            for (int c = 0; c < letras.get(i).texto().length(); c++) {
                todo.append(letras.get(i).texto().charAt(c));
                deQueLetra.add(i);
            }
        }
        int desde = todo.indexOf(buscado);
        if (desde < 0) {
            return Optional.empty();
        }
        List<Letra> suyas = letras.subList(deQueLetra.get(desde), deQueLetra.get(desde + buscado.length() - 1) + 1);
        TreeSet<Long> bases = new TreeSet<>();
        suyas.forEach(letra -> bases.add(Math.round(letra.base())));

        return Optional.of(new Caja(suyas.stream().mapToDouble(Letra::x).min().orElseThrow(),
                suyas.stream().mapToDouble(Letra::fin).max().orElseThrow(), bases.size(), suyas.getFirst().base()));
    }

    private static String unidas(List<Letra> letras) {
        StringBuilder todo = new StringBuilder();
        letras.forEach(letra -> todo.append(letra.texto()));

        return todo.toString();
    }
}

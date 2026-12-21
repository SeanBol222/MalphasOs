package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import java.awt.geom.Point2D;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;

/**
 * Las rayas horizontales que Chromium dibuja en una página del PDF —un borde de CSS sale como un rectángulo relleno de
 * un píxel de alto—, en píxeles CSS desde arriba (2026-12-20). Sirve para saber si la línea de arriba de un pie se
 * movió: la letra del pie puede bajar o subir sin que nada lo diga, la raya no.
 */
public final class RayasDelPdf {

    /** De puntos del PDF a píxeles CSS. */
    private static final double PX = 4.0 / 3.0;

    private RayasDelPdf() {
    }

    /** Una raya: de dónde a dónde va, en horizontal, y dónde empieza su borde de arriba. */
    public record Raya(double desde, double hasta, double arriba, double alto) {

        public double ancho() {
            return hasta - desde;
        }
    }

    /** Las rayas de la página, contada desde 1, de al menos ese ancho y como mucho dos píxeles de alto. */
    public static List<Raya> de(byte[] pdf, int pagina, double anchoMinimo) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            PDPage hoja = documento.getPage(pagina - 1);
            double altoDeLaHoja = hoja.getMediaBox().getHeight();
            List<Raya> rayas = new ArrayList<>();
            PDFGraphicsStreamEngine motor = new PDFGraphicsStreamEngine(hoja) {
                @Override
                public void appendRectangle(Point2D p0, Point2D p1, Point2D p2, Point2D p3) {
                    double x0 = Math.min(Math.min(p0.getX(), p1.getX()), Math.min(p2.getX(), p3.getX()));
                    double x1 = Math.max(Math.max(p0.getX(), p1.getX()), Math.max(p2.getX(), p3.getX()));
                    double y0 = Math.min(Math.min(p0.getY(), p1.getY()), Math.min(p2.getY(), p3.getY()));
                    double y1 = Math.max(Math.max(p0.getY(), p1.getY()), Math.max(p2.getY(), p3.getY()));
                    double ancho = (x1 - x0) * PX;
                    double alto = (y1 - y0) * PX;
                    if (ancho >= anchoMinimo && alto <= 2) {
                        rayas.add(new Raya(x0 * PX, x1 * PX, (altoDeLaHoja - y1) * PX, alto));
                    }
                }

                @Override
                public void drawImage(PDImage imagen) {
                }

                @Override
                public void clip(int regla) {
                }

                @Override
                public void moveTo(float x, float y) {
                }

                @Override
                public void lineTo(float x, float y) {
                }

                @Override
                public void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) {
                }

                @Override
                public Point2D getCurrentPoint() {
                    return new Point2D.Float();
                }

                @Override
                public void closePath() {
                }

                @Override
                public void endPath() {
                }

                @Override
                public void strokePath() {
                }

                @Override
                public void fillPath(int regla) {
                }

                @Override
                public void fillAndStrokePath(int regla) {
                }

                @Override
                public void shadingFill(COSName nombre) {
                }
            };
            motor.processPage(hoja);

            return rayas;
        } catch (IOException ilegible) {
            throw new UncheckedIOException(ilegible);
        }
    }
}

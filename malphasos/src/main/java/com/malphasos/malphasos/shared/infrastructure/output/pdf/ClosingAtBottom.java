package com.malphasos.malphasos.shared.infrastructure.output.pdf;

import java.awt.geom.Point2D;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.DoubleFunction;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/**
 * Lleva el cierre de un documento —las firmas y lo que va con ellas— al pie de la última página en que
 * cae, aunque sea lo único de esa página (2026-11-21, pedido por el usuario). Sin esto, cuando lo de
 * arriba no cabía en una hoja, las firmas subían a lo alto de la siguiente y quedaban a media página.
 *
 * <p><b>Por qué se mide el PDF y no se resuelve con CSS.</b> Con una sola página basta un
 * {@code margin-top: auto} dentro de una hoja de alto mínimo, y las plantillas lo siguen usando. Con
 * varias no: el relleno que se repite en cada trozo, la cabecera de tabla que se repite y las filas que
 * no se parten consumen alto que el cálculo de la hoja no ve, de modo que una hoja de cuatro páginas
 * empujaba el cierre a una quinta, solo y arriba. Probado contra Gotenberg el mismo día. Lo único que sabe
 * dónde cayó cada cosa es Chromium al paginar, y eso solo se lee en el PDF.
 *
 * <p>Así que se convierte una vez, se busca la última página con la {@link Spec#marca marca} del cierre y
 * la línea más baja que hay en ella por encima del {@link Spec#limite límite} —el pie de Gotenberg va
 * por debajo—, y se mide cuánto le falta para quedar donde quedaría si el documento cupiera en una
 * página: {@link Spec#baseObjetivo}. La plantilla mete ese hueco antes del cierre y se convierte otra
 * vez. Lo de antes del cierre no se mueve, así que solo cambia de sitio el cierre.
 */
public final class ClosingAtBottom {

    /** Por debajo de esto ya está al pie: no vale una segunda conversión. En puntos. */
    static final double YA_ESTA = 2;

    private ClosingAtBottom() {}

    /**
     * Qué es el cierre de un documento y dónde tiene que quedar, en puntos desde el borde de arriba.
     *
     * @param marca un texto que solo está en el cierre, o en él y en páginas anteriores
     * @param baseObjetivo la línea de base de la última línea del cierre cuando está al pie
     * @param limite lo que está más abajo no es del documento, sino del pie de cada página
     */
    public record Spec(String marca, double baseObjetivo, double limite) {}

    /** Dónde cayó el cierre: en qué página, contada desde 1, y la línea de base de su última línea. */
    public record Posicion(int pagina, double base) {}

    /**
     * Cuánto pedir en la primera vuelta, para un documento que sabe que bajar su cierre no es lineal
     * (2026-12-05): la hoja de vida lo baja con filas enteras, y las primeras pueden caer en la página de
     * antes. Si se equivoca, las vueltas siguientes corrigen como siempre.
     */
    @FunctionalInterface
    public interface PrimeraBajada {

        /**
         * @param pdf la primera conversión, con el cierre donde lo dejó el CSS
         * @param donde dónde cayó el cierre en ella
         * @param pixeles lo que habría que bajarlo si bajar fuera lineal, en píxeles CSS
         * @return lo que pedirle a la plantilla, en píxeles CSS
         */
        double pixeles(byte[] pdf, Posicion donde, double pixeles);
    }

    /** Lo que se pide si bajar es lineal: lo que falta. */
    private static final PrimeraBajada LINEAL = (pdf, donde, pixeles) -> pixeles;

    /**
     * Lo que se deja sin bajar, en píxeles CSS (2026-12-05). La línea objetivo está en el borde mismo de lo
     * que cabe: bajar justo lo calculado lo pasaba de página por medio píxel de redondeo de Chromium, y
     * la vuelta se descartaba y seguía a mitades. Medido con 80 informes de la base de desarrollo: 43 caían
     * ahí, y cada informe se convertía 3,4 veces de media; con este píxel, 2. Queda a 0,75 puntos del pie,
     * por debajo de {@link #YA_ESTA}.
     */
    static final double HOLGURA = 1;

    /**
     * Cuántas conversiones más, como mucho, para llegar al pie. En un informe, con {@link #HOLGURA}, basta
     * una; en la hoja de vida también desde que calcula su {@link PrimeraBajada}, salvo en alguna hoja rara.
     */
    static final int VUELTAS = 5;

    /**
     * Convierte con el cierre al pie de la última página en que cae.
     *
     * <p>La primera conversión lo deja donde diga el CSS; si le sobra sitio debajo, se baja eso y se mide
     * otra vez, porque Chromium no lo baja siempre lo calculado —al empezar una página descuenta parte del
     * margen, y una tabla que se alarga repite su cabecera—. Si se pasó del pie, sube lo que sobra, pero
     * nunca por encima de donde lo dejó el CSS. Si una vuelta lo pasa a otra página, se descarta y se
     * prueba con la mitad: más vale un poco por encima del pie que solo en una hoja nueva. No encontrarlo
     * no es un error: el PDF es válido, solo que sin acomodar.
     *
     * @param convertir el PDF, dados los píxeles CSS que hay que bajar el cierre
     */
    public static byte[] acomodar(DoubleFunction<byte[]> convertir, Spec cierre) {
        return acomodar(convertir, cierre, LINEAL);
    }

    /** Lo mismo, con lo que se pide en la primera vuelta calculado por el documento: ver {@link PrimeraBajada}. */
    public static byte[] acomodar(DoubleFunction<byte[]> convertir, Spec cierre, PrimeraBajada primera) {
        byte[] pdf = convertir.apply(0);
        Optional<Posicion> donde = posicion(pdf, cierre);
        double bajada = 0;
        double paso = 0;

        for (int vuelta = 0; vuelta < VUELTAS && donde.isPresent(); vuelta++) {
            if (paso == 0) {
                double falta = cierre.baseObjetivo() - donde.get().base();
                // Hacia arriba solo deshace lo que se bajó: lo que dejó el CSS no se sube. Hacia abajo, un
                // píxel menos, que subir nunca lo pasa de página.
                paso = Math.max(falta * 4 / 3 - (falta > 0 ? HOLGURA : 0), -bajada);

                if (Math.abs(paso) * 3 / 4 < YA_ESTA) {
                    break;
                }
                if (vuelta == 0) {
                    paso = primera.pixeles(pdf, donde.get(), paso);
                }
            }

            byte[] candidato = convertir.apply(bajada + paso);
            Optional<Posicion> ahora = posicion(candidato, cierre);

            if (ahora.isEmpty()) {
                break;
            }

            // Tampoco vale una que añada páginas: bajar el cierre hasta rozar el pie podía empujar el relleno
            // de debajo a una hoja nueva, en blanco salvo la cabecera y el pie (2026-12-03).
            if (ahora.get().pagina() != donde.get().pagina() || paginas(candidato) > paginas(pdf)) {
                paso /= 2;
                continue;
            }

            pdf = candidato;
            donde = ahora;
            bajada += paso;
            paso = 0;
        }

        return pdf;
    }

    /**
     * La última página con la marca del cierre y la línea más baja que hay en ella por encima del límite,
     * o nada si no está o el PDF no se puede leer.
     */
    public static Optional<Posicion> posicion(byte[] pdf, Spec cierre) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            for (int pagina = documento.getNumberOfPages(); pagina >= 1; pagina--) {
                Lineas lineas = new Lineas(cierre.limite());
                lineas.setStartPage(pagina);
                lineas.setEndPage(pagina);
                String texto = lineas.getText(documento);

                if (normalizar(texto).contains(normalizar(cierre.marca()))) {
                    return Optional.of(new Posicion(pagina, lineas.masBaja));
                }
            }
        } catch (IOException ilegible) {
            return Optional.empty();
        }

        return Optional.empty();
    }

    /** Si la página, contada desde 1, tiene ese texto, sin contar espacios. Falso si no se puede leer. */
    public static boolean contiene(byte[] pdf, int pagina, String texto) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            PDFTextStripper lector = new PDFTextStripper();
            lector.setStartPage(pagina);
            lector.setEndPage(pagina);

            return normalizar(lector.getText(documento)).contains(normalizar(texto));
        } catch (IOException ilegible) {
            return false;
        }
    }

    /**
     * El borde más bajo de lo dibujado en la página por encima del límite, en puntos desde arriba: dónde
     * acaba de verdad lo que hay en ella, aunque no tenga texto, como las líneas en blanco de un historial.
     * Cuenta solo lo que se pinta —relleno o trazo—, no los recortes, que Chromium declara a página entera.
     */
    public static OptionalDouble bordeMasBajo(byte[] pdf, int pagina, double limite) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            PDPage hoja = documento.getPage(pagina - 1);
            Trazos trazos = new Trazos(hoja, limite);
            trazos.processPage(hoja);

            return trazos.masBajo < 0 ? OptionalDouble.empty() : OptionalDouble.of(trazos.masBajo);
        } catch (IOException | IndexOutOfBoundsException ilegible) {
            return OptionalDouble.empty();
        }
    }

    /** Cuántas páginas tiene el PDF, o ninguna si no se puede leer. */
    static int paginas(byte[] pdf) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            return documento.getNumberOfPages();
        } catch (IOException ilegible) {
            return 0;
        }
    }

    /** El estilo que baja el cierre en la plantilla, o nada. Con punto decimal, sea cual sea el idioma. */
    public static String estilo(double pixeles) {
        return pixeles > 0 ? String.format(Locale.ROOT, "margin-top: %.2fpx", pixeles) : null;
    }

    /** El PDF parte los espacios como quiere: la marca se compara sin ellos. */
    private static String normalizar(String texto) {
        return texto.replaceAll("\\s+", "");
    }

    /** Lo pintado en una página: el borde inferior más bajo por encima del límite, de arriba abajo. */
    private static final class Trazos extends PDFGraphicsStreamEngine {

        private final double alto;
        private final double limite;
        private double enCurso = -1;
        private double masBajo = -1;

        Trazos(PDPage hoja, double limite) {
            super(hoja);
            this.alto = hoja.getMediaBox().getHeight();
            this.limite = limite;
        }

        private void punto(double y) {
            enCurso = Math.max(enCurso, alto - y);
        }

        private void pintar() {
            if (enCurso >= 0 && enCurso < limite) {
                masBajo = Math.max(masBajo, enCurso);
            }
            enCurso = -1;
        }

        @Override
        public void appendRectangle(Point2D p0, Point2D p1, Point2D p2, Point2D p3) {
            for (Point2D esquina : new Point2D[] {p0, p1, p2, p3}) {
                punto(esquina.getY());
            }
        }

        @Override
        public void moveTo(float x, float y) {
            punto(y);
        }

        @Override
        public void lineTo(float x, float y) {
            punto(y);
        }

        @Override
        public void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) {
            punto(y3);
        }

        @Override
        public void strokePath() {
            pintar();
        }

        @Override
        public void fillPath(int regla) {
            pintar();
        }

        @Override
        public void fillAndStrokePath(int regla) {
            pintar();
        }

        @Override
        public void endPath() {
            enCurso = -1;
        }

        @Override
        public void clip(int regla) {
            // Un recorte no se pinta: lo descarta el endPath que lo sigue.
        }

        @Override
        public void closePath() {
        }

        @Override
        public Point2D getCurrentPoint() {
            return new Point2D.Float(0, 0);
        }

        @Override
        public void drawImage(PDImage imagen) {
        }

        @Override
        public void shadingFill(COSName sombreado) {
        }
    }

    /**
     * La línea de base más baja de la página por encima del límite, sin el texto girado: el de una marca de
     * agua, como el «BORRADOR» del informe. Desde que va centrado en cada página (2026-12-03) sus letras
     * caen por debajo de donde el CSS deja las firmas de una continuación, y se tomaban por la última línea:
     * el cierre se quedaba 30 puntos por encima del pie.
     */
    private static final class Lineas extends PDFTextStripper {

        private final double limite;
        private double masBaja;

        Lineas(double limite) throws IOException {
            this.limite = limite;
        }

        @Override
        protected void writeString(String texto, List<TextPosition> letras) throws IOException {
            for (TextPosition letra : letras) {
                if (letra.getYDirAdj() < limite && !letra.getUnicode().isBlank() && !girada(letra)) {
                    masBaja = Math.max(masBaja, letra.getYDirAdj());
                }
            }

            super.writeString(texto, letras);
        }

        /** Escrita en ángulo: su matriz de texto tiene giro. */
        private static boolean girada(TextPosition letra) {
            return Math.abs(letra.getTextMatrix().getShearY()) > 0.01;
        }
    }
}

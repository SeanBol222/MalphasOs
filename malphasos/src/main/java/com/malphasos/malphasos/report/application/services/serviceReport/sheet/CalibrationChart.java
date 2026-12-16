package com.malphasos.malphasos.report.application.services.serviceReport.sheet;

import static com.malphasos.malphasos.report.application.model.CalibrationSheet.Grafica.IZQUIERDA;

import com.malphasos.malphasos.report.application.model.CalibrationSheet.Banda;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Grafica;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Marca;
import com.malphasos.malphasos.report.application.model.CalibrationSheet.Punto;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.DoubleUnaryOperator;

/**
 * La gráfica de una prueba del informe de calibración (maqueta aprobada el 2026-12-11): el error de cada punto como
 * un punto, su ±U como un bigote, y detrás la banda de ±EMP <b>de ese punto</b>, porque el EMP puede cambiar de un
 * punto a otro —una micropipeta tiene uno por volumen—. Se dibuja con los valores impresos, los mismos de la tabla:
 * lo que se ve en la gráfica es lo que se lee al lado.
 */
public final class CalibrationChart {

    /** El aire sobre el mayor de los EMP y de |E| + U, para que nada toque el borde. */
    static final double AIRE = 1.15;

    /** El ancho de la banda de un punto como parte de su hueco; el máximo lo dice el trazado de cada alto. */
    static final double BANDA = 0.62;

    public static final String LEYENDA = "E ± U de cada punto · banda gris: ±EMP del punto";

    /** La leyenda visible de la gráfica estrecha, que no cabe entera en sus 200 de ancho; su descripción sí es entera. */
    public static final String LEYENDA_ESTRECHA = "E ± U de cada punto · banda gris: ±EMP";

    private CalibrationChart() {
    }

    /**
     * Un punto de la gráfica.
     *
     * @param error el E impreso; nulo si el punto no tiene resultado
     * @param incertidumbre la U impresa; nula como el error
     */
    public record Entrada(String etiqueta, BigDecimal error, BigDecimal incertidumbre, BigDecimal emp, boolean conforme) {
    }

    /** La gráfica de 300 de ancho, o vacía si ningún punto tiene resultado: una gráfica sin puntos no dice nada. */
    public static Optional<Grafica> of(List<Entrada> entradas) {
        return of(entradas, Grafica.ANCHO);
    }

    /**
     * La gráfica de ese ancho —{@link Grafica#ANCHO} o {@link Grafica#ANCHO_ESTRECHO}—, o vacía si ningún punto tiene
     * resultado. Solo cambia el reparto de los puntos a lo ancho y la leyenda: la escala vertical es la misma.
     */
    public static Optional<Grafica> of(List<Entrada> entradas, int lienzo) {
        return of(entradas, lienzo, Grafica.Trazado.BAJO);
    }

    /**
     * La gráfica de ese ancho y ese alto: la de 340 × 200 bajo los resultados de una repetibilidad con puntos libres
     * lleva {@link Grafica.Trazado#GRANDE}. La leyenda es la estrecha solo en un lienzo más angosto que el de siempre.
     */
    public static Optional<Grafica> of(List<Entrada> entradas, int lienzo, Grafica.Trazado trazado) {
        if (entradas.stream().noneMatch(entrada -> entrada.error() != null)) {
            return Optional.empty();
        }

        double tope = entradas.stream()
                .mapToDouble(entrada -> Math.max(valor(entrada.emp()),
                        entrada.error() == null ? 0 : Math.abs(valor(entrada.error())) + valor(entrada.incertidumbre())))
                .max()
                .orElse(0);
        double escala = tope == 0 ? 1 : tope * AIRE;
        double alto = trazado.abajo() - trazado.arriba();
        DoubleUnaryOperator y = v -> trazado.arriba() + alto / 2 - v / escala * alto / 2;

        // El cero y cada EMP distinto, a los dos lados: son las líneas contra las que se lee cada punto.
        List<Marca> marcas = new ArrayList<>();
        marcas.add(new Marca(y.applyAsDouble(0), "0"));
        TreeSet<BigDecimal> emps = new TreeSet<>();
        entradas.stream().map(Entrada::emp).filter(emp -> emp != null && emp.signum() > 0)
                .forEach(emp -> emps.add(emp.stripTrailingZeros()));
        for (BigDecimal emp : emps) {
            String texto = CalibrationFormat.limpio(emp);
            marcas.add(new Marca(y.applyAsDouble(emp.doubleValue()), "+" + texto));
            marcas.add(new Marca(y.applyAsDouble(-emp.doubleValue()), "−" + texto));
        }

        int izquierda = izquierda(marcas, lienzo);
        double hueco = (double) (Grafica.derechaDe(lienzo) - izquierda) / entradas.size();
        double ancho = Math.min(hueco * BANDA, trazado.bandaMaxima());

        List<Banda> bandas = new ArrayList<>();
        List<Punto> puntos = new ArrayList<>();
        for (int i = 0; i < entradas.size(); i++) {
            Entrada entrada = entradas.get(i);
            double x = izquierda + hueco * (i + 0.5);
            if (entrada.emp() != null) {
                double emp = valor(entrada.emp());
                bandas.add(new Banda(x - ancho / 2, y.applyAsDouble(emp), ancho,
                        y.applyAsDouble(-emp) - y.applyAsDouble(emp)));
            }
            if (entrada.error() == null) {
                puntos.add(new Punto(x, null, null, null, entrada.etiqueta(), false));
            } else {
                double e = valor(entrada.error());
                double u = valor(entrada.incertidumbre());
                puntos.add(new Punto(x, y.applyAsDouble(e), y.applyAsDouble(e + u), y.applyAsDouble(e - u),
                        entrada.etiqueta(), !entrada.conforme()));
            }
        }

        return Optional.of(new Grafica(lienzo, trazado, izquierda, y.applyAsDouble(0), bandas, marcas, puntos,
                lienzo < Grafica.ANCHO ? LEYENDA_ESTRECHA : LEYENDA, LEYENDA));
    }

    /**
     * Dónde va el eje: {@link Grafica#IZQUIERDA} si la etiqueta más larga cabe antes, y si no, lo justo para que quepa
     * entera desde el borde. Con el eje siempre en 34, «+0,001» se cortaba por la izquierda y salía sin el signo: un
     * signo perdido en un informe es un dato falso. Se estima con el ancho de cada signo de Archivo a 12 px, hacia
     * arriba ({@link CalibrationColumnsFit#texto}), así que una gráfica cuyas etiquetas ya cabían no se mueve.
     *
     * <p>Con tope: el eje no pasa de la mitad del ancho dibujado, para que a los puntos les quede siempre hueco —sin él,
     * un EMP de quince cifras en la gráfica estrecha dejaba el eje más allá del borde derecho y el hueco de cada punto
     * en negativo—. Una etiqueta así se corta; ningún EMP real se le acerca.
     */
    static int izquierda(List<Marca> marcas, int lienzo) {
        double etiqueta = marcas.stream().mapToDouble(marca -> CalibrationColumnsFit.texto(marca.texto())).max()
                .orElse(0);
        int tope = Grafica.derechaDe(lienzo) / 2;

        return Math.min(tope, Math.max(IZQUIERDA, (int) Math.ceil(etiqueta + Grafica.ANTES_DEL_EJE)));
    }

    private static double valor(BigDecimal numero) {
        return numero == null ? 0 : numero.doubleValue();
    }
}

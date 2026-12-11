package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/**
 * El cálculo de un punto de calibración como lo pide la GUM (JCGM 100:2008): error, desviación estándar de
 * la muestra, incertidumbre combinada en cuadratura y expandida con k = 2, y la decisión de conformidad por
 * aceptación simple (2026-12-10).
 *
 * <p><b>Es una función pura de lo que se midió y de lo que dicen la plantilla y el patrón.</b> Nada de lo que
 * calcula se guarda: el reporte guarda las lecturas y la copia del patrón, y cada vez que se pide el informe
 * se recalcula con el mismo resultado. Por eso no hay un valor calculado que pueda quedar viejo.
 *
 * <p>Las cuentas se hacen en {@link BigDecimal} con 20 cifras significativas y {@code HALF_EVEN}, y la raíz
 * es la de {@link BigDecimal#sqrt}: el doble de las hojas de cálculo viejas daba 0,5 de más en el borde de
 * la tolerancia, y la conformidad se decide justo ahí. <b>La conformidad no pasa por la media</b>: la media
 * es una división que no termina, así que se decide con {@code |Σx − n·p| ≤ n·EMP}, que es exacta.
 *
 * <p>La incertidumbre de la repetibilidad {@code s/√n} solo existe con dos o más lecturas; la exactitud y las
 * posiciones, con una, combinan solo el patrón y la resolución.
 */
public final class GumCalculator {

    /** Cifras significativas de las cuentas intermedias. */
    public static final MathContext PRECISION = new MathContext(20, RoundingMode.HALF_EVEN);

    /** El factor de cobertura de la incertidumbre expandida: ≈ 95 % para una distribución normal. */
    public static final BigDecimal K = BigDecimal.valueOf(2);

    /** Cifras significativas con que se imprimen la {@code U} y la desviación. */
    static final int CIFRAS_IMPRESAS = 2;

    private static final BigDecimal DOS_RAIZ_DE_TRES = BigDecimal.valueOf(12).sqrt(PRECISION);

    private GumCalculator() {
    }

    /**
     * El resultado de un punto, sin redondear.
     *
     * @param media {@code x̄}
     * @param error {@code E = x̄ − p}
     * @param desviacion {@code s}, de la muestra; nula con una sola lectura
     * @param lecturas {@code n}
     * @param uRepetibilidad {@code s/√n}, cero con una sola lectura
     * @param uPatron {@code U/k} del patrón
     * @param uResolucion {@code d/(2√3)}
     * @param uResolucionEnCero lo mismo otra vez si el parámetro cuenta la resolución del cero; si no, cero
     * @param uCombinada {@code u_c}
     * @param uExpandida {@code U = k·u_c}
     * @param conforme {@code |E| ≤ EMP}
     * @param marcado {@code conforme} y {@code |E| + U > EMP}: el punto que la aceptación simple deja pasar y la
     *     banda de guarda no. Un punto no conforme no se marca: ya está fuera, y el asterisco avisa de lo que
     *     pasa por poco
     */
    public record PointResult(
            BigDecimal media,
            BigDecimal error,
            BigDecimal desviacion,
            int lecturas,
            BigDecimal uRepetibilidad,
            BigDecimal uPatron,
            BigDecimal uResolucion,
            BigDecimal uResolucionEnCero,
            BigDecimal uCombinada,
            BigDecimal uExpandida,
            boolean conforme,
            boolean marcado) {
    }

    /**
     * Lo que el informe imprime de un punto, redondeado (decidido el 2026-12-10): la {@code U} a dos cifras
     * significativas <b>hacia arriba</b> —nunca se promete menos incertidumbre de la que hay—, la media y el
     * error al último decimal de la {@code U}, y la desviación a dos cifras. La conformidad se decidió antes,
     * con lo sin redondear.
     *
     * <p><b>La escala de cada número es la que se imprime</b> (decidido por el usuario el 2026-12-11): las dos
     * cifras de la {@code U} y de la desviación se completan con ceros —una {@code s} exacta de 0,1 se imprime
     * 0,10 y una de 0,02, 0,020—, y una {@code s} de cero se imprime con los decimales de la {@code U} del punto:
     * con U = 0,31, s = 0,00. Así la pantalla escribe el {@code toPlainString()} de cada uno y nunca enseña un
     * número distinto del que se firma. Ninguno lleva exponente.
     */
    public record PrintedPoint(
            BigDecimal media, BigDecimal error, BigDecimal desviacion, BigDecimal uExpandida, boolean conforme,
            boolean marcado) {
    }

    /**
     * La incertidumbre típica de un patrón: la expandida que dice su certificado entre su factor de
     * cobertura.
     */
    public static BigDecimal uStandard(BigDecimal incertidumbre, BigDecimal factorCobertura) {
        Objects.requireNonNull(incertidumbre, "La incertidumbre del patrón es obligatoria");
        Objects.requireNonNull(factorCobertura, "El factor de cobertura del patrón es obligatorio");
        if (incertidumbre.signum() < 0) {
            throw new IllegalArgumentException("La incertidumbre de un patrón no es negativa");
        }
        if (factorCobertura.compareTo(BigDecimal.ONE) < 0) {
            throw new IllegalArgumentException("El factor de cobertura de un patrón es al menos 1");
        }

        return incertidumbre.divide(factorCobertura, PRECISION);
    }

    /**
     * Calcula un punto.
     *
     * @param referencia {@code p}: el valor nominal del punto, la carga en una prueba de posiciones, o lo que marcó
     *     el patrón en un punto libre (V71). Uno solo por punto, y por eso la conformidad sigue siendo exacta
     * @param lecturas lo que marcó el equipo; al menos una
     * @param emp error máximo permitido, mayor que cero
     * @param resolucion {@code d} del equipo, mayor que cero
     * @param resolucionEnCero si la resolución entra dos veces, como en una báscula
     * @param uPatron {@code U/k} del patrón, ver {@link #uStandard}
     */
    public static PointResult point(
            BigDecimal referencia,
            List<BigDecimal> lecturas,
            BigDecimal emp,
            BigDecimal resolucion,
            boolean resolucionEnCero,
            BigDecimal uPatron) {

        Objects.requireNonNull(referencia, "El punto necesita su valor de referencia");
        Objects.requireNonNull(emp, "El punto necesita su error máximo permitido");
        Objects.requireNonNull(resolucion, "El cálculo necesita la resolución del equipo");
        Objects.requireNonNull(uPatron, "El cálculo necesita la incertidumbre típica del patrón");
        if (lecturas == null || lecturas.isEmpty() || lecturas.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Un punto se calcula con todas sus lecturas, y al menos una");
        }
        if (emp.signum() <= 0) {
            throw new IllegalArgumentException("El error máximo permitido es mayor que cero");
        }
        if (resolucion.signum() <= 0) {
            throw new IllegalArgumentException("La resolución es mayor que cero");
        }
        if (uPatron.signum() < 0) {
            throw new IllegalArgumentException("La incertidumbre típica del patrón no es negativa");
        }

        int n = lecturas.size();
        BigDecimal cuenta = BigDecimal.valueOf(n);
        BigDecimal suma = lecturas.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal media = suma.divide(cuenta, PRECISION);
        BigDecimal error = media.subtract(referencia);

        BigDecimal desviacion = null;
        BigDecimal uRepetibilidad = BigDecimal.ZERO;
        if (n >= 2) {
            BigDecimal cuadrados = lecturas.stream()
                    .map(lectura -> lectura.subtract(media).pow(2, PRECISION))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            desviacion = cuadrados.divide(BigDecimal.valueOf(n - 1L), PRECISION).sqrt(PRECISION);
            uRepetibilidad = desviacion.divide(cuenta.sqrt(PRECISION), PRECISION);
        }

        BigDecimal uResolucion = resolucion.divide(DOS_RAIZ_DE_TRES, PRECISION);
        BigDecimal uEnCero = resolucionEnCero ? uResolucion : BigDecimal.ZERO;
        BigDecimal uCombinada = uRepetibilidad.pow(2, PRECISION)
                .add(uPatron.pow(2, PRECISION))
                .add(uResolucion.pow(2, PRECISION))
                .add(uEnCero.pow(2, PRECISION))
                .sqrt(PRECISION);
        BigDecimal uExpandida = uCombinada.multiply(K, PRECISION);

        // |Σx − n·p| ≤ n·EMP es |x̄ − p| ≤ EMP sin dividir: la media de tres lecturas no termina, y en el borde
        // de la tolerancia redondearla cambiaría la decisión.
        BigDecimal desvioTotal = suma.subtract(cuenta.multiply(referencia)).abs();
        boolean conforme = desvioTotal.compareTo(cuenta.multiply(emp)) <= 0;
        boolean marcado = conforme && error.abs().add(uExpandida).compareTo(emp) > 0;

        return new PointResult(media, error, desviacion, n, uRepetibilidad, uPatron, uResolucion, uEnCero,
                uCombinada, uExpandida, conforme, marcado);
    }

    /** Lo que se imprime de un punto: ver {@link PrintedPoint}. */
    public static PrintedPoint printed(PointResult punto) {
        BigDecimal u = uImpresa(punto.uExpandida());
        int decimales = Math.max(0, u.scale());

        return new PrintedPoint(
                punto.media().setScale(decimales, RoundingMode.HALF_EVEN),
                punto.error().setScale(decimales, RoundingMode.HALF_EVEN),
                desviacionImpresa(punto.desviacion(), decimales),
                u,
                punto.conforme(),
                punto.marcado());
    }

    /**
     * La {@code U} como se imprime: dos cifras significativas hacia arriba, completadas con ceros si la cuenta
     * diera una exacta de una cifra —0,3 se imprime 0,30—. Con la resolución en el presupuesto la {@code U} nunca
     * es exacta, pero el relleno no se deja a eso.
     */
    static BigDecimal uImpresa(BigDecimal uExpandida) {
        return conCifras(redondearArriba(uExpandida, CIFRAS_IMPRESAS));
    }

    /**
     * La desviación como se imprime: dos cifras significativas, completadas con ceros —0,1 se imprime 0,10—, y
     * cero con los decimales de la {@code U} del punto, porque un cero no tiene cifras significativas que contar.
     * Nula con una sola lectura.
     */
    static BigDecimal desviacionImpresa(BigDecimal desviacion, int decimalesDeU) {
        if (desviacion == null) {
            return null;
        }
        if (desviacion.signum() == 0) {
            return BigDecimal.ZERO.setScale(Math.max(0, decimalesDeU));
        }

        return conCifras(desviacion.round(new MathContext(CIFRAS_IMPRESAS, RoundingMode.HALF_UP)));
    }

    /**
     * Completa con ceros a la derecha hasta {@link #CIFRAS_IMPRESAS} cifras significativas un número ya redondeado a
     * ellas, sin cambiar su valor, y lo deja sin exponente. Cero se queda como está.
     */
    private static BigDecimal conCifras(BigDecimal redondeado) {
        if (redondeado.signum() != 0 && redondeado.precision() < CIFRAS_IMPRESAS) {
            redondeado = redondeado.setScale(redondeado.scale() + CIFRAS_IMPRESAS - redondeado.precision());
        }

        return sinExponente(redondeado);
    }

    /**
     * Sin notación de exponente: redondear 123 a dos cifras da {@code 1.2E+2} (escala negativa), que el informe y
     * el JSON imprimirían tal cual. Una escala negativa se lleva a cero, y 120 se lee 120.
     */
    private static BigDecimal sinExponente(BigDecimal valor) {
        return valor.scale() < 0 ? valor.setScale(0) : valor;
    }

    /** A {@code cifras} cifras significativas, siempre hacia arriba. Cero se queda en cero. */
    static BigDecimal redondearArriba(BigDecimal valor, int cifras) {
        if (valor.signum() == 0) {
            return BigDecimal.ZERO;
        }

        return valor.round(new MathContext(cifras, RoundingMode.CEILING));
    }
}

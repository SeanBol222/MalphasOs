package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;

/**
 * El cálculo de un punto de calibración como lo pide la GUM (JCGM 100:2008): error, desviación estándar de
 * la muestra, incertidumbre combinada en cuadratura y expandida con k = 2, y la decisión de conformidad por
 * aceptación simple (2026-12-10).
 *
 * <p><b>Es una función pura de lo que se midió y de lo que dicen la plantilla y el patrón.</b> Mientras el reporte
 * es borrador nada de lo que calcula se guarda: el reporte guarda las lecturas y la copia del patrón, y cada vez que
 * se pide se recalcula con el mismo resultado. <b>Al cerrar se congela</b> (2026-12-11, decidido por el usuario): lo
 * calculado ese día va al documento del informe, {@link CalibrationResults}, y un cerrado en versión 4 no vuelve a
 * llamar aquí; uno en versión 3 se recalcula contra su plantilla congelada y el día de su cierre. Por eso este
 * cálculo puede cambiar sin cambiar un informe firmado desde la versión 4.
 *
 * <p>Las cuentas se hacen en {@link BigDecimal} con 20 cifras significativas y {@code HALF_EVEN}, y la raíz
 * es la de {@link BigDecimal#sqrt}: el doble de las hojas de cálculo viejas daba 0,5 de más en el borde de
 * la tolerancia, y la conformidad se decide justo ahí. <b>La conformidad no pasa por la media</b>: la media
 * es una división que no termina, así que se decide con {@code |Σx − n·p| ≤ n·EMP}, que es exacta. Lo que se
 * imprime se redondea aparte y con otras reglas: ver {@link PrintedPoint}.
 *
 * <p><b>El patrón leído en cada toma</b> (2026-12-15, decidido por el usuario): en un punto libre de repetibilidad
 * cada lectura del equipo tiene la suya del patrón, y el punto se calcula sobre las diferencias
 * {@code dᵢ = xᵢ − pᵢ}: {@code E = Σd/n}, {@code s} de las {@code dᵢ} y la conformidad exacta {@code |Σd| ≤ n·EMP}. El
 * resto del presupuesto no cambia, y por eso {@code calculo} sigue en {@code GUM-1}. Una sola referencia es el caso
 * particular de todas iguales, y <b>da exactamente lo mismo que antes</b>, número a número y con la misma escala: con
 * un patrón constante se calcula por el mismo camino.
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
     * @param mediaPatron {@code p̄}, la media de lo que marcó el patrón en cada toma; nula donde el patrón no se lee
     *     por toma
     * @param error {@code E = x̄ − p}; con el patrón en cada toma, {@code Σd/n}
     * @param desviacion {@code s}, de la muestra —de las diferencias, con el patrón en cada toma—; nula con una sola
     *     lectura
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
            BigDecimal mediaPatron,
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

        /** Sin patrón por toma: la forma de todo punto con una sola referencia. */
        public PointResult(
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
            this(media, null, error, desviacion, lecturas, uRepetibilidad, uPatron, uResolucion, uResolucionEnCero,
                    uCombinada, uExpandida, conforme, marcado);
        }
    }

    /**
     * Lo que el informe imprime de un punto, redondeado (decidido el 2026-12-10): la {@code U} a dos cifras
     * significativas <b>hacia arriba</b> —nunca se promete menos incertidumbre de la que hay—, la media y el
     * error a la posición de la última cifra significativa de la {@code U}, y la desviación a dos cifras. La
     * conformidad se decidió antes, con lo sin redondear.
     *
     * <p><b>La media y el error se redondean como Excel</b> (decidido por el usuario el 2026-12-11): la mitad se
     * aleja del cero ({@code HALF_UP}), igual que la desviación, porque es como redondeaban las hojas con que la
     * empresa calibraba y el ingeniero las compara: 20,485 se imprime 20,49 y −0,025, −0,03. Y van a la posición de
     * la última cifra de la {@code U} <b>también cuando está a la izquierda de la coma</b>, como pide la GUM en
     * 7.2.6: con U = 130 la media de 1234,5 se imprime 1230, y con una U de 99,6 —que a dos cifras hacia arriba es
     * 100, con su última cifra en las decenas— la media va a decenas. La desviación no sigue esa regla: guarda la
     * suya, dos cifras significativas.
     *
     * <p><b>La escala de cada número es la que se imprime</b> (decidido por el usuario el 2026-12-11): las dos
     * cifras de la {@code U} y de la desviación se completan con ceros —una {@code s} exacta de 0,1 se imprime
     * 0,10 y una de 0,02, 0,020—, y una {@code s} de cero se imprime con los decimales de la {@code U} del punto:
     * con U = 0,31, s = 0,00; con una {@code U} sin decimales, 0. Así la pantalla escribe el
     * {@code toPlainString()} de cada uno y nunca enseña un número distinto del que se firma. <b>Ninguno tiene
     * escala negativa</b>, y por eso {@code toPlainString()} los escribe sin exponente; {@code toString()} sí lo
     * pondría a uno muy pequeño —una U de 0,00000058 es {@code 5.8E-7}—, y no es lo que se escribe.
     *
     * <p>La media del patrón, con el patrón en cada toma (2026-12-15), se imprime como la del equipo; nula en los demás.
     */
    public record PrintedPoint(
            BigDecimal media, BigDecimal mediaPatron, BigDecimal error, BigDecimal desviacion, BigDecimal uExpandida,
            boolean conforme, boolean marcado) {

        /** Sin patrón por toma. */
        public PrintedPoint(
                BigDecimal media, BigDecimal error, BigDecimal desviacion, BigDecimal uExpandida, boolean conforme,
                boolean marcado) {
            this(media, null, error, desviacion, uExpandida, conforme, marcado);
        }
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
     * Calcula un punto con una sola referencia.
     *
     * @param referencia {@code p}: el valor nominal del punto, la carga en una prueba de posiciones, o lo que marcó
     *     el patrón en un punto libre de exactitud (V71)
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
        validar(lecturas, emp, resolucion, uPatron);

        return calcular(Collections.nCopies(lecturas.size(), referencia), lecturas, emp, resolucion,
                resolucionEnCero, uPatron, false);
    }

    /**
     * Calcula un punto con el patrón leído en cada toma (2026-12-15): la referencia {@code i} es lo que marcó el patrón
     * en la toma de la lectura {@code i}. Con todas iguales da exactamente lo mismo que {@link #point(BigDecimal, List,
     * BigDecimal, BigDecimal, boolean, BigDecimal) point} con esa referencia, y además la media del patrón.
     *
     * @param referencias {@code pᵢ}, una por lectura y en su mismo orden
     * @param lecturas {@code xᵢ}, lo que marcó el equipo; al menos una
     */
    public static PointResult point(
            List<BigDecimal> referencias,
            List<BigDecimal> lecturas,
            BigDecimal emp,
            BigDecimal resolucion,
            boolean resolucionEnCero,
            BigDecimal uPatron) {

        validar(lecturas, emp, resolucion, uPatron);
        if (referencias == null || referencias.size() != lecturas.size()
                || referencias.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Con el patrón en cada toma, cada lectura lleva la suya del patrón");
        }

        return calcular(referencias, lecturas, emp, resolucion, resolucionEnCero, uPatron, true);
    }

    /**
     * La media de lo que marcó el patrón en cada toma, sin redondear, como la calcula {@link #point(List, List,
     * BigDecimal, BigDecimal, boolean, BigDecimal) point}: con todas iguales es esa misma, con su escala.
     */
    public static BigDecimal mediaPatron(List<BigDecimal> referencias) {
        if (referencias == null || referencias.isEmpty() || referencias.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("La media del patrón se calcula con todas sus lecturas, y al menos una");
        }
        BigDecimal primera = referencias.getFirst();
        if (referencias.stream().allMatch(p -> p.compareTo(primera) == 0)) {
            return primera;
        }

        return referencias.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(referencias.size()), PRECISION);
    }

    private static void validar(List<BigDecimal> lecturas, BigDecimal emp, BigDecimal resolucion, BigDecimal uPatron) {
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
    }

    /**
     * El cálculo de un punto. Con todas las referencias iguales va por el camino de siempre —{@code E = x̄ − p} y
     * {@code s} de las {@code xᵢ}—, que da lo mismo que las diferencias pero con la escala de antes: un informe ya
     * calculado no cambia ni en un cero. Si no, sobre las diferencias {@code dᵢ = xᵢ − pᵢ}.
     *
     * @param porToma si el resultado lleva la media del patrón: solo con el patrón leído en cada toma
     */
    private static PointResult calcular(
            List<BigDecimal> referencias,
            List<BigDecimal> lecturas,
            BigDecimal emp,
            BigDecimal resolucion,
            boolean resolucionEnCero,
            BigDecimal uPatron,
            boolean porToma) {

        int n = lecturas.size();
        BigDecimal cuenta = BigDecimal.valueOf(n);
        BigDecimal suma = lecturas.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal media = suma.divide(cuenta, PRECISION);
        BigDecimal primera = referencias.getFirst();
        boolean constante = referencias.stream().allMatch(p -> p.compareTo(primera) == 0);

        BigDecimal mediaPatron = mediaPatron(referencias);
        // Σp exacto: con un patrón constante, n·p, como siempre.
        BigDecimal sumaPatron = constante ? cuenta.multiply(primera)
                : referencias.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        List<BigDecimal> diferencias = constante ? lecturas
                : IntStream.range(0, n)
                        .mapToObj(i -> lecturas.get(i).subtract(referencias.get(i)))
                        .toList();
        BigDecimal error = constante ? media.subtract(primera)
                : suma.subtract(sumaPatron).divide(cuenta, PRECISION);
        // El centro de las diferencias: x̄ con un patrón constante —s de las xᵢ, que es la de las dᵢ—, y si no, Σd/n.
        BigDecimal centro = constante ? media : error;

        BigDecimal desviacion = null;
        BigDecimal uRepetibilidad = BigDecimal.ZERO;
        if (n >= 2) {
            BigDecimal cuadrados = diferencias.stream()
                    .map(diferencia -> diferencia.subtract(centro).pow(2, PRECISION))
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

        // |Σx − Σp| ≤ n·EMP es |x̄ − p̄| ≤ EMP sin dividir: la media de tres lecturas no termina, y en el borde
        // de la tolerancia redondearla cambiaría la decisión. Con un patrón constante, Σp es n·p: |Σx − n·p|.
        BigDecimal desvioTotal = suma.subtract(sumaPatron).abs();
        boolean conforme = desvioTotal.compareTo(cuenta.multiply(emp)) <= 0;
        boolean marcado = conforme && error.abs().add(uExpandida).compareTo(emp) > 0;

        return new PointResult(media, porToma ? mediaPatron : null, error, desviacion, n, uRepetibilidad, uPatron,
                uResolucion, uEnCero, uCombinada, uExpandida, conforme, marcado);
    }

    /** Lo que se imprime de un punto: ver {@link PrintedPoint}. */
    public static PrintedPoint printed(PointResult punto) {
        BigDecimal u = uConSuPosicion(punto.uExpandida());
        // La escala de la U redondeada es la posición de su última cifra: 2 en 0,31, −1 en 130 (1,3E+2).
        int posicion = u.scale();

        return new PrintedPoint(
                aLaPosicionDeU(punto.media(), posicion),
                punto.mediaPatron() == null ? null : aLaPosicionDeU(punto.mediaPatron(), posicion),
                aLaPosicionDeU(punto.error(), posicion),
                desviacionImpresa(punto.desviacion(), posicion),
                sinEscalaNegativa(u),
                punto.conforme(),
                punto.marcado());
    }

    /**
     * La {@code U} como se imprime: dos cifras significativas hacia arriba, completadas con ceros si la cuenta
     * diera una exacta de una cifra —0,3 se imprime 0,30—, y sin escala negativa. Con la resolución en el
     * presupuesto la {@code U} nunca es exacta, pero el relleno no se deja a eso.
     */
    static BigDecimal uImpresa(BigDecimal uExpandida) {
        return sinEscalaNegativa(uConSuPosicion(uExpandida));
    }

    /**
     * La {@code U} redondeada y completada, <b>con</b> la escala negativa que le dé el redondeo: es la que dice a qué
     * posición van la media y el error.
     */
    private static BigDecimal uConSuPosicion(BigDecimal uExpandida) {
        return completarCifras(redondearArriba(uExpandida, CIFRAS_IMPRESAS));
    }

    /**
     * La media o el error a la posición de la última cifra de la {@code U}, con la mitad alejándose del cero, como
     * Excel: 20,485 da 20,49 y −0,005 da −0,01. Con una posición negativa redondea a decenas o a centenas: 1234,5
     * con U = 130 da 1230. Un error que redondea a cero sale sin signo, porque {@link BigDecimal} no tiene cero
     * negativo.
     */
    private static BigDecimal aLaPosicionDeU(BigDecimal valor, int posicion) {
        return sinEscalaNegativa(valor.setScale(posicion, RoundingMode.HALF_UP));
    }

    /**
     * La desviación como se imprime: dos cifras significativas, completadas con ceros —0,1 se imprime 0,10—, y
     * cero con los decimales de la {@code U} del punto, porque un cero no tiene cifras significativas que contar:
     * con una {@code U} cuya última cifra está a la izquierda de la coma, 0. Nula con una sola lectura.
     *
     * @param posicionDeU la escala de la {@code U} redondeada; negativa si su última cifra son las decenas o más
     */
    static BigDecimal desviacionImpresa(BigDecimal desviacion, int posicionDeU) {
        if (desviacion == null) {
            return null;
        }
        if (desviacion.signum() == 0) {
            return BigDecimal.ZERO.setScale(Math.max(0, posicionDeU));
        }

        BigDecimal redondeada = desviacion.round(new MathContext(CIFRAS_IMPRESAS, RoundingMode.HALF_UP));

        return sinEscalaNegativa(completarCifras(redondeada));
    }

    /**
     * Completa con ceros a la derecha hasta {@link #CIFRAS_IMPRESAS} cifras significativas un número ya redondeado a
     * ellas, sin cambiar su valor. Cero se queda como está. Puede dejar una escala negativa: 1E+2 se completa a
     * 1,0E+2.
     */
    private static BigDecimal completarCifras(BigDecimal redondeado) {
        if (redondeado.signum() != 0 && redondeado.precision() < CIFRAS_IMPRESAS) {
            return redondeado.setScale(redondeado.scale() + CIFRAS_IMPRESAS - redondeado.precision());
        }

        return redondeado;
    }

    /**
     * Sin escala negativa al escribir; se escribe con {@code toPlainString()}. Redondear 123 a dos cifras da
     * {@code 1.2E+2}, de escala −1, y llevarla a cero no cambia el valor: 120. Lo que esto garantiza es que
     * {@code toPlainString()} escribe el número entero sin exponente; {@code toString()} lo seguiría poniendo en uno
     * muy pequeño, como {@code 5.8E-7}, y por eso no es lo que se escribe.
     */
    private static BigDecimal sinEscalaNegativa(BigDecimal valor) {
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

package com.malphasos.malphasos.shared.domain.numeric;

import java.math.BigDecimal;

/**
 * Un número que llega de fuera no puede traer una escala que haga trabajar de más a la máquina que lo normaliza.
 *
 * <p>{@code 1e-100000000} es un número de seis caracteres, pero llevarlo a seis decimales con {@code setScale} es
 * dividirlo entre una potencia de diez de cien millones de cifras, y {@code 1e100000000} multiplicarlo: una
 * petición pequeña que ocupa un hilo y la memoria del servidor durante minutos. Los normalizadores de lecturas,
 * condiciones, resolución, fichas y plantillas llaman aquí <b>antes de hacer ninguna cuenta</b>, y lo que traiga
 * más de {@value #ESCALA_MAXIMA} decimales, o una potencia de diez más allá de ese tamaño, se rechaza como un dato
 * inválido —un 400— sin tocarlo.
 *
 * <p>El límite es sobre la escala que el número trae escrita, no sobre su valor: ningún campo de MalphasOS pide más
 * de seis decimales, de modo que dieciocho dan una holgura enorme y no rechazan nada que alguien escriba de verdad.
 */
public final class SaneDecimal {

    /** El valor absoluto máximo de la escala: 18 decimales, o un exponente de hasta 18 hacia el otro lado. */
    public static final int ESCALA_MAXIMA = 18;

    /**
     * Lo que se rechaza, dicho para quien lo escribió. Es una constante para que la anotación de la puerta,
     * {@code SaneScale}, diga lo mismo que el dominio: una anotación solo admite constantes.
     */
    public static final String LIMITE = "no se admiten más de " + ESCALA_MAXIMA
            + " decimales ni un exponente mayor que " + ESCALA_MAXIMA;

    private SaneDecimal() {
    }

    /**
     * Si la escala que el número trae escrita es razonable: la regla única, que usan el dominio y la puerta. Nulo lo
     * es, porque decidir si falta es de quien llama.
     */
    public static boolean isSane(BigDecimal valor) {
        // La escala es un int que BigDecimal ya trae calculado: mirarla no hace ninguna cuenta. Math.abs de
        // Integer.MIN_VALUE seguiria siendo negativo, y por eso se compara con el limite en los dos sentidos.
        return valor == null || (valor.scale() <= ESCALA_MAXIMA && valor.scale() >= -ESCALA_MAXIMA);
    }

    /**
     * Devuelve el mismo número si su escala es razonable; nulo se deja pasar, que decidir si falta es de quien llama.
     *
     * @param campo cómo se llama el dato, para el mensaje: va entre paréntesis, así que sirve cualquier etiqueta —«una
     *     lectura», «voltaje», «valor de un punto de «Masa»»—
     * @throws IllegalArgumentException si la escala pasa de {@value #ESCALA_MAXIMA} en un sentido o en otro
     */
    public static BigDecimal require(BigDecimal valor, String campo) {
        if (!isSane(valor)) {
            throw new IllegalArgumentException(
                    "Un número tiene una escala fuera de lo razonable (" + campo + "): " + LIMITE);
        }

        return valor;
    }
}

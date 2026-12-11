package com.malphasos.malphasos.report.application.services.serviceReport.sheet;

import static com.malphasos.malphasos.report.application.services.serviceReport.sheet.SheetFormat.SIN_DATO;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * Cómo escribe el informe de calibración sus números (decidido por el usuario el 2026-12-11): coma decimal, «+» o «−»
 * tipográfico en el error, «±» delante de la U, y sin separador de miles.
 *
 * <p><b>No redondea nada.</b> Los resultados llegan como el texto exacto que imprimió la calibración —el
 * {@code toPlainString()} de cada valor impreso, con un «-» ASCII si es negativo—, y aquí solo se cambian el punto
 * por la coma y se compone el signo, como hace la pantalla. Lo medido —lecturas, referencias, cargas— se escribe con
 * sus cifras significativas y al menos los decimales de la resolución del equipo: primero se quitan los ceros finales
 * —la base guarda seis decimales— y después se completa con ceros hasta la resolución. Ninguna cifra distinta de cero
 * se pierde, porque no se redondea; un cero final que se anotó más allá de la resolución sí se va.
 */
public final class CalibrationFormat {

    private static final char MENOS = '−';

    private CalibrationFormat() {
    }

    /** «20.48» → «20,48»; «-0.02» → «−0,02». El texto exacto, sin redondear. */
    public static String numero(String plano) {
        if (plano == null) {
            return SIN_DATO;
        }
        String coma = plano.replace('.', ',');

        return coma.startsWith("-") ? MENOS + coma.substring(1) : coma;
    }

    /** El error impreso: «+1,00», «−2,0», y sin signo si es cero, «0,000». */
    public static String error(String plano) {
        if (plano == null) {
            return SIN_DATO;
        }
        int signo = new BigDecimal(plano).signum();

        return signo > 0 ? "+" + numero(plano) : numero(plano);
    }

    /** La U impresa: «±0,31». */
    public static String incertidumbre(String plano) {
        return plano == null ? SIN_DATO : "±" + numero(plano);
    }

    /** Un valor sin los ceros de sobra que pone la base: 2.000000 → «2», 0.300000 → «0,3». */
    public static String limpio(BigDecimal valor) {
        return valor == null ? SIN_DATO : numero(sinCeros(valor).toPlainString());
    }

    /**
     * Una lectura, una referencia o una carga con al menos los decimales de la resolución (d = 0,1 → «40,0»), y con los
     * que tenga si son más: 20,45 con d = 0,1 sigue siendo «20,45». Sin sus ceros finales antes de completar: 20,50 con
     * d = 0,1 es «20,5». Sin resolución, sin ceros finales.
     */
    public static String medido(BigDecimal valor, BigDecimal resolucion) {
        if (valor == null) {
            return SIN_DATO;
        }
        BigDecimal propio = sinCeros(valor);
        int decimales = Math.max(propio.scale(), resolucion == null ? 0 : sinCeros(resolucion).scale());

        return numero(propio.setScale(Math.max(decimales, 0)).toPlainString());
    }

    /** El EMP de un punto: «±3», y «±0,5 †» si es interpolado. */
    public static String emp(BigDecimal emp, boolean interpolado) {
        return emp == null ? SIN_DATO : "±" + limpio(emp) + (interpolado ? " †" : "");
    }

    /** El texto y su unidad con un espacio: «0,1 °C». Sin unidad, el texto. */
    public static String conUnidad(String texto, String unidad) {
        return unidad == null || unidad.isBlank() || SIN_DATO.equals(texto) ? texto : texto + " " + unidad;
    }

    /**
     * Un nombre dentro de una frase, con minúscula inicial como en la maqueta: «Patrón: termohigrómetro digital KTJ
     * TA218B», «todos de humedad relativa». Si su primera palabra lleva otra mayúscula —una sigla o una marca: «KTJ»,
     * «pH-metro», «JUEGO DE PESAS»— o una cifra —una fórmula: «O2», «CO2», «SpO2»— se queda como se escribió, y
     * también si no empieza por una palabra.
     */
    public static String enFrase(String nombre) {
        if (nombre == null || nombre.isEmpty()) {
            return nombre;
        }
        int fin = nombre.indexOf(' ');
        String primera = fin < 0 ? nombre : nombre.substring(0, fin);
        if (primera.isEmpty()
                || primera.substring(1).chars().anyMatch(Character::isUpperCase)
                || primera.chars().anyMatch(Character::isDigit)) {
            return nombre;
        }

        return nombre.substring(0, 1).toLowerCase(Locale.forLanguageTag("es")) + nombre.substring(1);
    }

    /** Sin ceros a la derecha y sin escala negativa: 100 sigue siendo 100 y no 1E+2. */
    private static BigDecimal sinCeros(BigDecimal valor) {
        BigDecimal sin = valor.stripTrailingZeros();

        return sin.scale() < 0 ? sin.setScale(0) : sin;
    }
}

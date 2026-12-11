package com.malphasos.malphasos.report.domain.serviceReport.calibration;

import com.malphasos.malphasos.shared.domain.numeric.SaneDecimal;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Las condiciones ambientales en que se calibró (2026-12-10): temperatura y humedad al comenzar y al
 * terminar, y la presión si se midió.
 *
 * <p>Son <b>condiciones de ensayo que se registran</b>, no factores que entren en la incertidumbre: así lo
 * dice la skill de metrología, y es lo que las hojas de cálculo de antes hacían mal con valores fijos. Las
 * unidades no se guardan porque son las del informe: °C, %HR y hPa.
 *
 * <p>Cada valor es opcional mientras el reporte es un borrador, porque se toman en momentos distintos; las
 * cuatro primeras se exigen al cerrar y la presión no ({@link #completa()}).
 */
public record AmbientConditions(
        BigDecimal temperaturaInicial,
        BigDecimal temperaturaFinal,
        BigDecimal humedadInicial,
        BigDecimal humedadFinal,
        BigDecimal presion) {

    /** Seis decimales y ocho enteros, como {@code numeric(14, 6)} de la plantilla. */
    static final int DECIMALES = 6;

    static final int CIFRAS_ENTERAS = 8;

    private static final BigDecimal LIMITE = BigDecimal.TEN.pow(CIFRAS_ENTERAS);

    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    public AmbientConditions {
        temperaturaInicial = normalizar(temperaturaInicial, "la temperatura inicial");
        temperaturaFinal = normalizar(temperaturaFinal, "la temperatura final");
        humedadInicial = humedad(humedadInicial, "la humedad inicial");
        humedadFinal = humedad(humedadFinal, "la humedad final");
        presion = normalizar(presion, "la presion");
        if (presion != null && presion.signum() <= 0) {
            throw new IllegalArgumentException("La presion es mayor que cero");
        }
    }

    /** Sin ninguna: la de un reporte al que todavía no se le ha dicho nada. */
    public static AmbientConditions empty() {
        return new AmbientConditions(null, null, null, null, null);
    }

    /** Las cuatro que se exigen para cerrar. La presión es opcional. */
    public boolean completa() {
        return temperaturaInicial != null && temperaturaFinal != null && humedadInicial != null
                && humedadFinal != null;
    }

    /** Cuáles de las cuatro obligatorias faltan, por su nombre, para decirlo en el error. */
    public List<String> faltantes() {
        List<String> faltan = new ArrayList<>();
        if (temperaturaInicial == null) {
            faltan.add("temperatura inicial");
        }
        if (temperaturaFinal == null) {
            faltan.add("temperatura final");
        }
        if (humedadInicial == null) {
            faltan.add("humedad inicial");
        }
        if (humedadFinal == null) {
            faltan.add("humedad final");
        }

        return faltan;
    }

    private static BigDecimal humedad(BigDecimal valor, String campo) {
        BigDecimal normal = normalizar(valor, campo);
        if (normal != null && (normal.signum() < 0 || normal.compareTo(CIEN) > 0)) {
            throw new IllegalArgumentException("La humedad relativa está entre 0 y 100 %HR: " + campo);
        }

        return normal;
    }

    static BigDecimal normalizar(BigDecimal valor, String campo) {
        if (valor == null) {
            return null;
        }
        SaneDecimal.require(valor, campo);
        if (valor.abs().compareTo(LIMITE) >= 0) {
            throw new IllegalArgumentException("El valor de " + campo + " tiene como mucho " + CIFRAS_ENTERAS
                    + " cifras enteras");
        }

        return valor.setScale(DECIMALES, RoundingMode.HALF_UP);
    }
}

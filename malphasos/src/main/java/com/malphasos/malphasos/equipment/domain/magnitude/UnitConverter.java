package com.malphasos.malphasos.equipment.domain.magnitude;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Convierte un valor entre dos unidades de una misma magnitud, con sus factores a la unidad base (V78): valor × factor
 * de origen ÷ factor de destino, en {@code BigDecimal}. Puro: no sabe de patrones ni de certificados.
 *
 * <p>Solo convierte si las dos unidades son de la misma magnitud y las dos tienen factor; si no, no hay conversión y lo
 * dice. Cuando la división no termina —entre mmHg y psi, por ejemplo— se toman 34 cifras significativas redondeando
 * <b>hacia arriba</b>, de modo que el resultado nunca queda por debajo del valor exacto: es una incertidumbre, y al
 * recortarla después a seis decimales hacia arriba tampoco baja.
 */
public final class UnitConverter {

    private static final MathContext CIFRAS = new MathContext(34, RoundingMode.UP);

    private UnitConverter() {
    }

    public static Optional<BigDecimal> convert(BigDecimal valor, MeasurementUnit origen, MeasurementUnit destino) {
        return convert(valor, origen.magnitudId(), origen.factorConversion(), destino.magnitudId(),
                destino.factorConversion());
    }

    public static Optional<BigDecimal> convert(
            BigDecimal valor, UUID magnitudOrigen, BigDecimal factorOrigen, UUID magnitudDestino,
            BigDecimal factorDestino) {
        if (!convertibles(magnitudOrigen, factorOrigen, magnitudDestino, factorDestino) || valor == null) {
            return Optional.empty();
        }
        if (factorOrigen.compareTo(factorDestino) == 0) {
            return Optional.of(valor);
        }

        BigDecimal resultado = valor.multiply(factorOrigen).divide(factorDestino, CIFRAS).stripTrailingZeros();

        return Optional.of(resultado.scale() < 0 ? resultado.setScale(0) : resultado);
    }

    /** Si dos unidades se convierten entre sí: la misma magnitud y las dos con un factor positivo. */
    public static boolean convertibles(
            UUID magnitudOrigen, BigDecimal factorOrigen, UUID magnitudDestino, BigDecimal factorDestino) {
        return magnitudOrigen != null && Objects.equals(magnitudOrigen, magnitudDestino)
                && factorOrigen != null && factorOrigen.signum() > 0
                && factorDestino != null && factorDestino.signum() > 0;
    }
}

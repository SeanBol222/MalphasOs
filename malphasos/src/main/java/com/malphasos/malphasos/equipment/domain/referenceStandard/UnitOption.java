package com.malphasos.malphasos.equipment.domain.referenceStandard;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * Una unidad vigente del catálogo, tal como se le ofrece a quien lee un certificado (V77).
 *
 * <p><b>Se ofrece por su etiqueta y no por su símbolo</b>: el símbolo no identifica una unidad —V10 siembra «%» en
 * humedad relativa y en concentración—, y una respuesta que solo dijera «%» no diría cuál. La etiqueta lleva la
 * magnitud: «% (Humedad relativa)».
 *
 * @param etiqueta lo que se le muestra a la IA y lo que ella devuelve; única entre las que se ofrecen
 * @param magnitudId su magnitud, para saber a qué se convierte (V78); nula si no se sabe
 * @param factorConversion cuántas unidades base de su magnitud vale (V78); nulo, no se convierte
 */
public record UnitOption(UUID id, String simbolo, String etiqueta, UUID magnitudId, BigDecimal factorConversion) {

    public UnitOption {
        Objects.requireNonNull(id);
        Objects.requireNonNull(simbolo);
        etiqueta = etiqueta == null || etiqueta.isBlank() ? simbolo : etiqueta;
    }

    /** Sin magnitud ni factor: no se convierte. */
    public UnitOption(UUID id, String simbolo, String etiqueta) {
        this(id, simbolo, etiqueta, null, null);
    }

    /** La etiqueta de una unidad con su magnitud: «°C (Temperatura)». Sin magnitud, el símbolo solo. */
    public static UnitOption of(UUID id, String simbolo, String magnitud) {
        return of(id, simbolo, magnitud, null, null);
    }

    /** Con su magnitud y su factor, para convertir entre unidades de la misma magnitud (V78). */
    public static UnitOption of(UUID id, String simbolo, String magnitud, UUID magnitudId, BigDecimal factor) {
        return new UnitOption(id, simbolo,
                magnitud == null || magnitud.isBlank() ? simbolo : simbolo + " (" + magnitud.strip() + ")",
                magnitudId, factor);
    }

    /** Si se convierte: tiene magnitud y un factor positivo. */
    public boolean convertible() {
        return magnitudId != null && factorConversion != null && factorConversion.signum() > 0;
    }
}

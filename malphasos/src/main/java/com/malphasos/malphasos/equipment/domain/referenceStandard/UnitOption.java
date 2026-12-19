package com.malphasos.malphasos.equipment.domain.referenceStandard;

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
 */
public record UnitOption(UUID id, String simbolo, String etiqueta) {

    public UnitOption {
        Objects.requireNonNull(id);
        Objects.requireNonNull(simbolo);
        etiqueta = etiqueta == null || etiqueta.isBlank() ? simbolo : etiqueta;
    }

    /** La etiqueta de una unidad con su magnitud: «°C (Temperatura)». Sin magnitud, el símbolo solo. */
    public static UnitOption of(UUID id, String simbolo, String magnitud) {
        return new UnitOption(id, simbolo,
                magnitud == null || magnitud.isBlank() ? simbolo : simbolo + " (" + magnitud.strip() + ")");
    }
}

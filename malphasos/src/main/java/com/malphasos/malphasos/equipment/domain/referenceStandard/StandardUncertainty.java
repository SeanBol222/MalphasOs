package com.malphasos.malphasos.equipment.domain.referenceStandard;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * La incertidumbre expandida que el certificado vigente de un equipo patrón declara para una unidad, con su
 * factor de cobertura (V70). Se declara en la unidad del parámetro donde el patrón se usa: MalphasOS no
 * convierte unidades.
 */
public record StandardUncertainty(UUID idUnidad, BigDecimal incertidumbre, BigDecimal factorCobertura) {
}

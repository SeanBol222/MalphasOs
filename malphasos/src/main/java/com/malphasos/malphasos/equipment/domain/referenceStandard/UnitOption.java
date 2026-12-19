package com.malphasos.malphasos.equipment.domain.referenceStandard;

import java.util.UUID;

/** Una unidad vigente del catálogo, tal como se le ofrece a quien lee un certificado: solo su símbolo (V77). */
public record UnitOption(UUID id, String simbolo) {
}

package com.malphasos.malphasos.equipment.application.model.calibration;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import java.util.List;
import java.util.UUID;

/**
 * Una calibración con los nombres de sus tipos (V75), para la pantalla que la edita: el agregado solo guarda los
 * identificadores, y la pantalla no debería pedir los tipos uno a uno.
 *
 * @param tipos los de la calibración, por nombre; vacía en la «sin declarar»
 */
public record CalibrationTemplateDetail(CalibrationTemplate plantilla, List<TypeRef> tipos) {

    public CalibrationTemplateDetail {
        tipos = List.copyOf(tipos);
    }

    /** Un tipo asociado: su nombre y si está vigente. */
    public record TypeRef(UUID id, String nombre, boolean activo) {
    }
}

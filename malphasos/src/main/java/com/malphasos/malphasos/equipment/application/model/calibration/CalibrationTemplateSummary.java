package com.malphasos.malphasos.equipment.application.model.calibration;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import java.util.List;
import java.util.UUID;

/**
 * Una fila de la lista de calibraciones (V75): su nombre, su familia, sus parámetros con el símbolo de su unidad,
 * sus tipos por nombre y cuántos patrones distintos admite entre todos sus parámetros.
 */
public record CalibrationTemplateSummary(
        UUID id, String nombre, CalibrationFamily familia, List<ParameterRef> parametros, List<TypeName> tipos,
        int patrones) {

    public CalibrationTemplateSummary {
        parametros = List.copyOf(parametros);
        tipos = List.copyOf(tipos);
    }

    /** @param unidad el símbolo de la unidad, como se imprime */
    public record ParameterRef(String nombre, String unidad) {
    }

    public record TypeName(UUID id, String nombre) {
    }
}

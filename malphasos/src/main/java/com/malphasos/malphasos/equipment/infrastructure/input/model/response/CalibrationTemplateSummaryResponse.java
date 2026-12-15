package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateSummary;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

/** Una fila de la lista de calibraciones del catálogo (V75). */
@Schema(name = "CalibrationTemplateSummaryResponse")
public record CalibrationTemplateSummaryResponse(
        UUID id,
        String nombre,
        CalibrationFamily familia,
        @Schema(description = "En el orden en que se imprimen") List<ParameterResponse> parametros,
        @Schema(description = "Los tipos que se calibran con ella, por nombre") List<TypeResponse> tipos,
        @Schema(description = "Cuántos patrones distintos admite entre todos sus parámetros") int patrones) {

    @Schema(name = "CalibrationTemplateSummaryParameterResponse")
    public record ParameterResponse(String nombre, @Schema(description = "El símbolo de su unidad") String unidad) {
    }

    @Schema(name = "CalibrationTemplateSummaryTypeResponse")
    public record TypeResponse(UUID id, String nombre) {
    }

    public static CalibrationTemplateSummaryResponse from(CalibrationTemplateSummary resumen) {
        return new CalibrationTemplateSummaryResponse(
                resumen.id(), resumen.nombre(), resumen.familia(),
                resumen.parametros().stream()
                        .map(parametro -> new ParameterResponse(parametro.nombre(), parametro.unidad())).toList(),
                resumen.tipos().stream().map(tipo -> new TypeResponse(tipo.id(), tipo.nombre())).toList(),
                resumen.patrones());
    }
}

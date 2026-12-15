package com.malphasos.malphasos.equipment.infrastructure.input.model.request;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.DeclareCalibrationTemplateRequest.ParameterRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Una calibración nueva en el catálogo (V75), con su familia, que no cambia después. Nace sin tipos: se le asocian
 * con {@code PATCH /calibration-templates/{id}/equipment-types}. La estructura con la que nace cada familia la arma
 * la pantalla; el servidor solo valida las reglas de la familia.
 */
@Schema(name = "CreateCalibrationTemplateRequest")
public record CreateCalibrationTemplateRequest(
        @Schema(description = "Único entre las calibraciones vigentes, sin mirar mayúsculas ni los espacios de los"
                + " bordes", requiredMode = Schema.RequiredMode.REQUIRED)
        @Size(max = 120, message = "El nombre de una calibración tiene como mucho 120 caracteres") String nombre,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "Una calibración necesita su familia") CalibrationFamily familia,
        @Schema(description = "Lo que imprime la portada", requiredMode = Schema.RequiredMode.REQUIRED)
        @Size(max = 2000, message = "El método tiene como mucho 2000 caracteres") String metodo,
        @NotNull(message = "La lista de parámetros es obligatoria")
        @Size(min = 1, max = 50, message = "Una calibración tiene entre 1 y 50 parámetros")
        List<@NotNull(message = "Cada parámetro necesita sus datos") @Valid ParameterRequest> parametros) {

    public List<ParameterDraft> toDrafts() {
        return DeclareCalibrationTemplateRequest.toDrafts(parametros);
    }
}

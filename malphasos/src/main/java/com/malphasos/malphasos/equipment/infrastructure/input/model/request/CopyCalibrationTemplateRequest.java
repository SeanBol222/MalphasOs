package com.malphasos.malphasos.equipment.infrastructure.input.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/** El nombre de la copia de una calibración (V75): «Duplicar». */
@Schema(name = "CopyCalibrationTemplateRequest")
public record CopyCalibrationTemplateRequest(
        @Schema(description = "Único entre las calibraciones vigentes", requiredMode = Schema.RequiredMode.REQUIRED)
        @Size(max = 120, message = "El nombre de una calibración tiene como mucho 120 caracteres") String nombre) {
}

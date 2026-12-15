package com.malphasos.malphasos.equipment.infrastructure.input.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Los tipos que se calibran con una calibración (V75): la lista entera, sin repetidos; vacía, los quita todos. Un
 * tipo que estaba en otra calibración se mueve a esta.
 */
@Schema(name = "AssignCalibrationTemplateTypesRequest")
public record AssignCalibrationTemplateTypesRequest(
        @NotNull(message = "La lista de tipos es obligatoria, aunque esté vacía")
        @Size(max = 500, message = "Una calibración se asocia a como mucho 500 tipos por petición")
        List<@NotNull(message = "Cada tipo necesita su identificador") UUID> tipos) {
}

package com.malphasos.malphasos.equipment.infrastructure.input.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/**
 * Los equipos que pasan a otra área (2026-12-18). De 1 a 500 y sin repetir: eso lo comprueba el servicio, que
 * lo responde con {@code ERR_EQUIPMENT_007} como las demás reglas del traslado.
 */
@Schema(name = "RelocateManyRequest")
public record RelocateManyRequest(
        @Schema(description = "De 1 a 500 equipos, sin repetir", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "idsEquipos es obligatorio")
        List<UUID> idsEquipos) {
}

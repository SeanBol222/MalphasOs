package com.malphasos.malphasos.equipment.infrastructure.input.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Corrige el modelo y la serie de una unidad que nada cita (2026-12-05). */
@Schema(name = "ClientEquipmentIdentityRequest")
public record ClientEquipmentIdentityRequest(
        @NotNull(message = "El modelo es obligatorio") UUID idModelo,
        @Size(max = 50)
        @Schema(description = "Vacia, la unidad queda con la serie provisional")
        String serie) {
}

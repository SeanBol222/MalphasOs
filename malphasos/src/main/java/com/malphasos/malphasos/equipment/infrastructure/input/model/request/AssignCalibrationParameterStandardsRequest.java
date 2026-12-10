package com.malphasos.malphasos.equipment.infrastructure.input.model.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Los equipos patrón con que se calibra un parámetro: la lista entera. Vacía, los quita todos. */
public record AssignCalibrationParameterStandardsRequest(
        @NotNull(message = "La lista de patrones es obligatoria, aunque esté vacía")
        @Size(max = 100, message = "Un parámetro admite como mucho 100 patrones")
        List<@NotNull(message = "Cada patrón necesita su identificador") UUID> patrones) {
}

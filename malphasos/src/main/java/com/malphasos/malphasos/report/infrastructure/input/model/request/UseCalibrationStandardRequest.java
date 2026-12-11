package com.malphasos.malphasos.report.infrastructure.input.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Qué equipo patrón del catálogo se usa para calibrar un parámetro. */
@Schema(name = "UseCalibrationStandardRequest")
public record UseCalibrationStandardRequest(
        @NotNull(message = "Hay que decir qué patrón se usó")
        @Schema(description = "Un patron activo que el catalogo admite para este parametro y que declara su"
                + " incertidumbre en la unidad del parametro")
        UUID idEquipoPatron) {
}

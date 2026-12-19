package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** Si este servidor lee certificados con IA, y lo que admite una subida (V77). */
@Schema(name = "CertificateReadingAvailability")
public record CertificateReadingAvailabilityResponse(
        @Schema(description = "Falso sin clave: se puede subir el PDF y escribir a mano") boolean lecturaDisponible,
        @Schema(example = "20971520") int maximoBytes,
        @Schema(example = "30") int maximoPaginas) {
}

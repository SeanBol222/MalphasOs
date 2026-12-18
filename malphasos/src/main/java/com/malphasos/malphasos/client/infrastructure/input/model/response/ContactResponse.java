package com.malphasos.malphasos.client.infrastructure.input.model.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import lombok.Builder;

/** Un contacto del cliente, correo o teléfono. */
@Builder
@Schema(name = "ContactResponse")
public record ContactResponse(
        UUID id,
        String valor,
        boolean estadoActivo,
        @Schema(description = "Si alguien lo escogio para salir en los documentos (V76). Que salga lo dice "
                + "correosEnDocumentos o telefonosEnDocumentos: sin ninguno escogido salen los dos primeros")
        boolean enDocumentos) {
}

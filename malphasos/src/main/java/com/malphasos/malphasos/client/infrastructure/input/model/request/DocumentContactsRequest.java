package com.malphasos.malphasos.client.infrastructure.input.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/**
 * Qué teléfonos y qué correos del cliente salen en sus documentos (V76). Las dos listas son obligatorias y pueden ir
 * vacías: vacía es que nadie escoge esa clase de contacto, y salen los dos primeros vigentes.
 */
@Schema(name = "DocumentContactsRequest")
public record DocumentContactsRequest(
        @Schema(description = "De 0 a 2 telefonos del cliente, vigentes y sin repetir (V76)",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "idsTelefonos es obligatorio; una lista vacia es que nadie escoge")
        List<UUID> idsTelefonos,
        @Schema(description = "De 0 a 2 correos del cliente, vigentes y sin repetir (V76)",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "idsCorreos es obligatorio; una lista vacia es que nadie escoge")
        List<UUID> idsCorreos) {
}

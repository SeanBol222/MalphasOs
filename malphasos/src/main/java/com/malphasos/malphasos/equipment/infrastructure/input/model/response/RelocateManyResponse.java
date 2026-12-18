package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

/**
 * Lo que dejó un traslado por lote (2026-12-18), equipo por equipo: los que quedaron en el área de destino y
 * los que no, con el código y el mensaje de la regla que los frenó, los mismos que daría el traslado de uno.
 */
@Schema(name = "RelocateManyResponse")
public record RelocateManyResponse(
        @Schema(description = "Los que quedaron en el area de destino, tambien los que ya estaban en ella",
                requiredMode = Schema.RequiredMode.REQUIRED)
        List<UUID> trasladados,
        @Schema(description = "Los que no se trasladaron, y por que", requiredMode = Schema.RequiredMode.REQUIRED)
        List<Rejected> rechazados) {

    /** Un equipo que no se trasladó. */
    @Schema(name = "RelocationRejectedResponse")
    public record Rejected(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            UUID idEquipo,
            @Schema(description = "No existe (006), es de otro cliente (010) o esta en una orden sin ejecutar (021)",
                    allowableValues = {"ERR_EQUIPMENT_006", "ERR_EQUIPMENT_010", "ERR_EQUIPMENT_021"},
                    requiredMode = Schema.RequiredMode.REQUIRED)
            String codigo,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String mensaje) {
    }
}

package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** Que cita a una unidad, y si por eso su modelo y su serie se pueden corregir (2026-12-05). */
@Schema(name = "ClientEquipmentUsageResponse")
public record ClientEquipmentUsageResponse(
        @Schema(description = "Reportes de servicio, en cualquier estado") long reportes,
        @Schema(description = "Intervenciones de la historia adicional, tambien las retiradas")
        long intervencionesExternas,
        @Schema(description = "Si tiene foto") boolean foto,
        @Schema(description = "Si nada la cita: el modelo y la serie se pueden corregir") boolean corregible,
        @Schema(description = "El modelo que tiene ahora, para dejarlo elegido en la ventana de correccion")
        UUID idModelo) {
}

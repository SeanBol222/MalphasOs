package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(name = "EquipmentTypeOverviewResponse", description = "Una pagina del listado de tipos de equipo")
public record EquipmentTypeOverviewResponse(
        List<Fila> filas,
        @Schema(description = "Cuantos tipos cumplen la busqueda, no cuantos trae esta pagina") long total,
        @Schema(description = "La pagina, empezando en cero") int pagina,
        int tamano) {

    @Schema(name = "EquipmentTypeOverviewRow")
    public record Fila(
            @Schema(description = "El tipo entero, con sus verificaciones activas") EquipmentTypeResponse tipo,
            @Schema(description = "Sus modelos vigentes") long modelos,
            @Schema(description = "Los protocolos que tiene asignados hoy") int pasos,
            @Schema(description = "El nombre del protocolo de mas prioridad; nulo sin protocolo") String primerPaso) {
    }
}

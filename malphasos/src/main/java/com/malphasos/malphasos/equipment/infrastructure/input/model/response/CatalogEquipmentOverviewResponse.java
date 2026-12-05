package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

@Schema(name = "CatalogEquipmentOverviewResponse", description = "Una pagina del listado de equipos del catalogo")
public record CatalogEquipmentOverviewResponse(
        List<Fila> filas,
        @Schema(description = "Cuantos equipos cumplen la busqueda, no cuantos trae esta pagina") long total,
        @Schema(description = "La pagina, empezando en cero") int pagina,
        int tamano) {

    @Schema(name = "CatalogEquipmentOverviewRow")
    public record Fila(
            UUID id,
            UUID idTipoEquipo,
            @Schema(description = "El nombre de su tipo") String tipo,
            UUID idMarca,
            @Schema(description = "El nombre de su marca") String marca,
            boolean estadoActivo) {
    }
}

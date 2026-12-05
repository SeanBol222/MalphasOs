package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

@Schema(name = "CatalogModelOverviewResponse", description = "Una pagina del listado de modelos del catalogo")
public record CatalogModelOverviewResponse(
        List<Fila> filas,
        @Schema(description = "Cuantos modelos cumplen la busqueda, no cuantos trae esta pagina") long total,
        @Schema(description = "La pagina, empezando en cero") int pagina,
        int tamano) {

    @Schema(name = "CatalogModelOverviewRow")
    public record Fila(
            UUID id,
            String nombre,
            UUID idEquipo,
            @Schema(description = "El nombre del tipo de su equipo del catalogo") String tipo,
            @Schema(description = "El nombre de la marca de su equipo del catalogo") String marca,
            UUID idFabricante,
            @Schema(description = "El nombre de su fabricante") String fabricante,
            @Schema(description = "Su registro INVIMA; nulo si no tiene") String invima,
            boolean estadoActivo) {
    }
}

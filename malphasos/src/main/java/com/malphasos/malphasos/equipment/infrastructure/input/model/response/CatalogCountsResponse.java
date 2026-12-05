package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CatalogCountsResponse", description = "Cuantas piezas vigentes tiene el catalogo, para sus pestanas")
public record CatalogCountsResponse(
        long tipos, long marcas, long fabricantes, long equipos, long modelos, long protocolos, long patrones) {
}

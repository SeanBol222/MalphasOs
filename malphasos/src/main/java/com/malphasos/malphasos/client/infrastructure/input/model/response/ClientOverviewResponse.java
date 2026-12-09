package com.malphasos.malphasos.client.infrastructure.input.model.response;

import com.malphasos.malphasos.client.domain.client.IdentificationType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Schema(name = "ClientOverviewResponse", description = "Una pagina del listado de clientes, con lo que tiene cada uno")
public record ClientOverviewResponse(
        List<Fila> filas,
        @Schema(description = "Cuantos clientes cumplen la busqueda, no cuantos trae esta pagina") long total,
        @Schema(description = "La pagina, empezando en cero") int pagina,
        int tamano,
        @Schema(description = "De todos los clientes activos que se pueden ver: no cambia con la busqueda")
        Totales totales,
        @Schema(description = "Cuantos clientes de cada situacion con la busqueda y los filtros, menos la situacion; "
                + "nulo sin equipment.read")
        Situaciones situaciones) {

    @Schema(name = "ClientOverviewRow")
    public record Fila(
            UUID id,
            String sigla,
            String razonSocial,
            String documento,
            IdentificationType tipoIdentificacion,
            boolean estadoActivo,
            @Schema(description = "Las ciudades de sus sedes abiertas, por nombre y sin repetir") List<String> ciudades,
            @Schema(description = "Sus sedes abiertas") long sedes,
            @Schema(description = "Sus equipos en servicio; nulo sin equipment.read") Long equipos,
            @Schema(description = "Cuantos de ellos quedaron fuera de servicio en su ultimo servicio; nulo sin "
                    + "equipment.read") Long fueraDeServicio,
            @Schema(description = "El ultimo servicio de alguno de sus equipos; nulo si no hay, o sin equipment.read")
            LocalDateTime ultimoServicio) {
    }

    @Schema(name = "ClientOverviewTotals")
    public record Totales(
            @Schema(description = "Clientes activos") long clientes,
            @Schema(description = "Sus sedes abiertas") long sedes,
            @Schema(description = "Sus equipos en servicio; nulo sin equipment.read") Long equipos) {
    }

    @Schema(name = "ClientOverviewSituations")
    public record Situaciones(
            long todos,
            @Schema(description = "Con algun equipo fuera de servicio") long fueraDeServicio,
            @Schema(description = "Con equipos y ningun servicio en el ultimo ano") long sinServicioUnAnio,
            @Schema(description = "Sin equipos en servicio") long sinEquipos) {
    }
}

package com.malphasos.malphasos.workorder.infrastructure.input.model.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

/** Los patrones que la orden lleva para un tipo de equipo de los que tiene (V60). */
@Schema(name = "WorkOrderStandardsResponse")
public record WorkOrderStandardsResponse(
        @Schema(description = "Un tipo de equipo con equipos en la orden") UUID idTipoEquipo,
        @Schema(description = "Los patrones que lleva para el, ordenados por identificador; vacia si ninguno")
        List<UUID> patrones,
        @Schema(description = "Los patrones entre los que se elige para este tipo: los que el catalogo admite en sus"
                + " verificaciones y, en una orden de calibracion, en los parametros de su plantilla. Ordenados por"
                + " identificador")
        List<UUID> admitidos,
        @Schema(description = "Los parametros de la plantilla de calibracion del tipo, en el orden de la plantilla, con"
                + " los patrones que admite cada uno. Vacia salvo en una orden de calibracion cuyo tipo tiene la"
                + " plantilla declarada. Es una lectura: los patrones se eligen por tipo, en patrones")
        List<Parametro> parametros) {

    /** Un parametro de la plantilla de calibracion del tipo, con los patrones que el catalogo admite para el. */
    @Schema(name = "WorkOrderStandardsParameterResponse")
    public record Parametro(
            @Schema(description = "El parametro de la plantilla") UUID idParametro,
            @Schema(description = "Su nombre, como en la plantilla") String nombre,
            @Schema(description = "La unidad en que se calibra") UUID idUnidad,
            @Schema(description = "El simbolo de esa unidad") String unidad,
            @Schema(description = "Los patrones que el catalogo admite para este parametro, ordenados por"
                    + " identificador; vacia si ninguno")
            List<UUID> admitidos) {
    }
}

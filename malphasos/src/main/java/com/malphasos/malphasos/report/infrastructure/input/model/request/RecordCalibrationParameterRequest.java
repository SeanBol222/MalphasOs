package com.malphasos.malphasos.report.infrastructure.input.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * La resolución del equipo y las lecturas de un parámetro de la plantilla, completas: sustituyen a las
 * anteriores del parámetro, como la tabla de una verificación. La unidad no se envía: es la del parámetro.
 *
 * <p>Los topes de tamaño —200 puntos, 100 lecturas por punto— son los de la plantilla con holgura: sin ellos una
 * petición puede pedir miles de filas antes de que nadie mire contra qué plantilla va.
 */
@Schema(name = "RecordCalibrationParameterRequest")
public record RecordCalibrationParameterRequest(
        @NotNull(message = "La resolucion del equipo es obligatoria para registrar lecturas")
        @Schema(description = "La resolucion del equipo, en la unidad del parametro; mayor que cero")
        BigDecimal resolucion,

        @NotEmpty(message = "Un parametro sin lecturas no se registra")
        @Size(max = 200, message = "Un parametro no tiene mas de 200 puntos")
        @Valid
        List<Point> puntos) {

    @Schema(name = "RecordCalibrationParameterPoint")
    public record Point(
            @NotNull(message = "Las lecturas dicen de que punto de la plantilla son")
            @Schema(description = "Un punto de este parametro en la plantilla del tipo")
            UUID idPunto,

            @Schema(description = "Con cual de los patrones del parametro se tomaron. Nulo: cuenta el de mayor"
                    + " incertidumbre tipica")
            UUID idPatron,

            @NotEmpty(message = "Un punto sin lecturas no se registra")
            @Size(max = 100, message = "No se admiten mas de 100 lecturas por punto")
            @Valid
            List<Reading> lecturas) {
    }

    @Schema(name = "RecordCalibrationParameterReading")
    public record Reading(
            @Schema(description = "Cual de las N lecturas del punto es; no mas de las que su prueba declara")
            @Min(value = 1, message = "La lectura se numera desde 1")
            @Max(value = 100, message = "No se admiten mas de 100 lecturas por punto")
            int secuencia,

            @NotNull(message = "Una lectura necesita su valor") BigDecimal valor) {
    }
}

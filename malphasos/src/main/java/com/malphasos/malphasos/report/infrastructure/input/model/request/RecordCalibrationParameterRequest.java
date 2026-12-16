package com.malphasos.malphasos.report.infrastructure.input.model.request;

import com.malphasos.malphasos.shared.infrastructure.input.validation.SaneScale;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * La resolución del equipo y las lecturas de un parámetro de la plantilla, completas: sustituyen a las
 * anteriores del parámetro, como la tabla de una verificación. La unidad no se envía: es la del parámetro.
 *
 * <p>En un punto libre de la plantilla —sin nominal ni posición, V71— va además la lectura del patrón, una por
 * punto, también en la repetibilidad, donde el patrón se lee una vez y el equipo en cada toma (2026-12-16): el error se
 * calcula contra ella. Un punto puede llevar solo esa lectura mientras se toman las del equipo, y en un punto con
 * nominal o en una posición se rechaza.
 *
 * <p>La resolución siempre; los puntos, opcionales: sin ellos se vacía la tabla (decidido el 2026-12-11). Sin
 * puntos —o con la lista vacía— se borran todas las lecturas del parámetro, también las del patrón, y se guarda
 * solo la resolución, que es como el ingeniero la anota antes de medir o vacía una tabla que tomó mal; los patrones
 * se quedan. Sin resolución la petición se rechaza aquí, con un 400 que nombra el campo, venga con puntos o sin
 * ellos. Un punto o una lectura nulos dentro de su lista también son un 400, no un fallo del servidor.
 *
 * <p>Los topes de tamaño —200 puntos, 100 lecturas por punto— son los de la plantilla con holgura: sin ellos una
 * petición puede pedir miles de filas antes de que nadie mire contra qué plantilla va.
 */
@Schema(name = "RecordCalibrationParameterRequest")
public record RecordCalibrationParameterRequest(
        @NotNull(message = "La resolución del equipo es obligatoria")
        @SaneScale
        @Schema(description = "La resolucion del equipo, en la unidad del parametro; mayor que cero. Siempre: sola,"
                + " guarda la resolucion y deja el parametro sin lecturas")
        BigDecimal resolucion,

        @Size(max = 200, message = "Un parámetro no tiene más de 200 puntos")
        @Schema(description = "La tabla completa del parametro. Vacia o ausente borra todas sus lecturas, tambien las"
                + " del patron, y deja la resolucion y los patrones")
        @Valid
        List<@NotNull(message = "Un punto de la tabla no puede ser nulo") Point> puntos) {

    @Schema(name = "RecordCalibrationParameterPoint")
    public record Point(
            @NotNull(message = "Las lecturas dicen de qué punto de la plantilla son")
            @Schema(description = "Un punto de este parametro en la plantilla del tipo")
            UUID idPunto,

            @SaneScale
            @Schema(description = "Lo que marco el patron, una vez por punto, solo en un punto libre (sin valor nominal"
                    + " ni posicion, V71), de exactitud o de repetibilidad: el error del punto se calcula contra ella."
                    + " Se rechaza en un punto con valor nominal o en una posicion. Puede ser negativa")
            BigDecimal lecturaPatron,

            @Schema(description = "Las lecturas del equipo. Pueden faltar si viene la lectura del patron, pero no las"
                    + " dos")
            @Size(max = 100, message = "No se admiten más de 100 lecturas por punto")
            @Valid
            List<@NotNull(message = "Una lectura del punto no puede ser nula") Reading> lecturas) {
    }

    @Schema(name = "RecordCalibrationParameterReading")
    public record Reading(
            @Schema(description = "Cual de las N lecturas del punto es; no mas de las que su prueba declara")
            @Min(value = 1, message = "La lectura se numera desde 1")
            @Max(value = 100, message = "No se admiten más de 100 lecturas por punto")
            int secuencia,

            @NotNull(message = "Una lectura necesita su valor") @SaneScale BigDecimal valor) {
    }
}

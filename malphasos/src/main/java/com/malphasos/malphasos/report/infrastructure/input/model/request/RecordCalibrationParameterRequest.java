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
 * <p>En un punto libre de la plantilla —sin nominal ni posición, V71— va además lo que marcó el patrón: en la
 * exactitud una lectura por punto, {@code lecturaPatron}, y en la repetibilidad una en cada toma,
 * {@code lecturasPatron} (2026-12-15), con la misma {@code secuencia} que la lectura del equipo de esa toma. El error se
 * calcula contra ellas. Un punto puede llevar solo lo del patrón mientras se toman las del equipo, y donde no cabe se
 * rechaza.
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
            @Schema(description = "Lo que marco el patron, solo en un punto libre de exactitud (sin valor nominal ni"
                    + " posicion, V71): el error del punto se calcula contra ella. Se rechaza en un punto con valor"
                    + " nominal, en una posicion y en un punto de repetibilidad, que lleva lecturasPatron. Puede ser"
                    + " negativa")
            BigDecimal lecturaPatron,

            @Schema(description = "Las lecturas del equipo. Pueden faltar si viene lo del patron, pero no todo")
            @Size(max = 100, message = "No se admiten más de 100 lecturas por punto")
            @Valid
            List<@NotNull(message = "Una lectura del punto no puede ser nula") Reading> lecturas,

            @Schema(description = "Lo que marco el patron en cada toma, solo en un punto libre de repetibilidad"
                    + " (2026-12-15): la de la secuencia i es la pareja de la lectura i del equipo. Opcional, con los"
                    + " topes de lecturas; se rechaza en cualquier otro punto y con una secuencia mayor que las"
                    + " repeticiones de la prueba. Pueden ser negativas")
            @Size(max = 100, message = "No se admiten más de 100 lecturas del patrón por punto")
            @Valid
            List<@NotNull(message = "Una lectura del patrón no puede ser nula") Reading> lecturasPatron) {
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

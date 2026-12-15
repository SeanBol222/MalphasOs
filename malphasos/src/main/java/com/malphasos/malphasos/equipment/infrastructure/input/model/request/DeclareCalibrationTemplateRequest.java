package com.malphasos.malphasos.equipment.infrastructure.input.model.request;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.PointDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.TestDraft;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Una calibración (V70, compartida desde V75), entera: su nombre, su método y sus parámetros; lo que se envía es lo
 * que queda. La familia no está: no cambia. Una lista de parámetros vacía ya no la retira, es inválida: se retira
 * con {@code DELETE}. Las reglas de cada nivel las dice el agregado, con su mensaje.
 */
// Los @Size de texto miden el texto tal cual llega y el dominio lo mide recortado: la petición es más estricta a
// propósito, y el frontend recorta antes de enviar.
@Schema(name = "DeclareCalibrationTemplateRequest")
public record DeclareCalibrationTemplateRequest(
        @Schema(description = "Único entre las calibraciones vigentes, sin mirar mayúsculas ni los espacios de los"
                + " bordes", requiredMode = Schema.RequiredMode.REQUIRED)
        @Size(max = 120, message = "El nombre de una calibración tiene como mucho 120 caracteres") String nombre,
        @Schema(description = "Lo que imprime la portada", requiredMode = Schema.RequiredMode.REQUIRED)
        @Size(max = 2000, message = "El método tiene como mucho 2000 caracteres") String metodo,
        @NotNull(message = "La lista de parámetros es obligatoria")
        @Size(min = 1, max = 50, message = "Una calibración tiene entre 1 y 50 parámetros")
        List<@NotNull(message = "Cada parámetro necesita sus datos") @Valid ParameterRequest> parametros) {

    @Schema(name = "CalibrationParameterRequest")
    public record ParameterRequest(
            @Schema(description = "El de un parámetro que la plantilla ya tiene, para conservarlo; sin él, nace uno nuevo")
            UUID id,
            @Size(max = 80, message = "El nombre de un parámetro tiene como mucho 80 caracteres") String nombre,
            UUID idUnidad,
            @Schema(description = "Si la resolución entra dos veces en el presupuesto, como en una báscula. Falso si no va")
            Boolean resolucionEnCero,
            @NotNull(message = "Cada parámetro necesita sus pruebas")
            @Size(min = 1, max = 3, message = "Cada parámetro necesita entre 1 y 3 pruebas, una de cada forma como mucho")
            List<@NotNull(message = "Cada prueba necesita sus datos") @Valid TestRequest> pruebas) {
    }

    @Schema(name = "CalibrationTestRequest")
    public record TestRequest(
            CalibrationShape forma,
            @Schema(description = "Lecturas por punto: 1 en exactitud y posiciones, de 2 a 30 en repetibilidad")
            Integer repeticiones,
            @Schema(description = "Solo en posiciones: la única carga, mayor que cero")
            BigDecimal carga,
            @NotNull(message = "Cada prueba necesita sus puntos")
            @Size(min = 1, max = 200, message = "Cada prueba necesita entre 1 y 200 puntos")
            List<@NotNull(message = "Cada punto necesita sus datos") @Valid PointRequest> puntos) {
    }

    @Schema(name = "CalibrationPointRequest")
    public record PointRequest(
            @Schema(description = "El valor nominal; nulo en una posición y en un punto libre, que se compara contra"
                    + " la lectura del patrón (V71)")
            BigDecimal valor,
            @Schema(description = "El nombre de la posición; solo en la prueba de posiciones")
            @Size(max = 60, message = "El nombre de una posición tiene como mucho 60 caracteres") String posicion,
            @Schema(description = "Error máximo permitido, absoluto y en la unidad del parámetro") BigDecimal emp,
            @Schema(description = "Si el EMP lo calculó el editor por interpolación. Falso si no va") Boolean empInterpolado) {
    }

    public List<ParameterDraft> toDrafts() {
        return toDrafts(parametros);
    }

    /** Lo pedido, como lo recibe el agregado. Lo usa también el alta, que lleva los mismos parámetros. */
    public static List<ParameterDraft> toDrafts(List<ParameterRequest> parametros) {
        return parametros.stream()
                .map(parametro -> new ParameterDraft(
                        parametro.id(), parametro.nombre(), parametro.idUnidad(), Boolean.TRUE.equals(parametro.resolucionEnCero()),
                        parametro.pruebas() == null ? null : parametro.pruebas().stream()
                                .map(prueba -> new TestDraft(
                                        prueba == null ? null : prueba.forma(),
                                        prueba == null ? null : prueba.repeticiones(),
                                        prueba == null ? null : prueba.carga(),
                                        prueba == null || prueba.puntos() == null ? null : prueba.puntos().stream()
                                                .map(punto -> punto == null ? null : new PointDraft(
                                                        punto.valor(), punto.posicion(), punto.emp(),
                                                        Boolean.TRUE.equals(punto.empInterpolado())))
                                                .toList()))
                                .toList()))
                .toList();
    }
}

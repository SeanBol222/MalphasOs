package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateDetail;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Una calibración del catálogo (V70, compartida desde V75): su nombre, su familia, su método, sus parámetros y los
 * tipos que se calibran con ella. La de un tipo que no se calibra es la «sin declarar»: {@code id}, {@code nombre},
 * {@code familia} y {@code metodo} nulos, {@code activa} falsa y las listas vacías.
 */
@Schema(name = "CalibrationTemplateResponse")
public record CalibrationTemplateResponse(
        @Schema(description = "Nulo en la «sin declarar»: el tipo no se calibra", types = {"string", "null"},
                format = "uuid")
        UUID id,
        @Schema(description = "Nulo en la «sin declarar»", types = {"string", "null"}) String nombre,
        @Schema(description = "Nula en la «sin declarar». Se elige al crear la calibración y no cambia",
                types = {"string", "null"})
        CalibrationFamily familia,
        @Schema(description = "Falsa si está retirada, y en la «sin declarar»") boolean activa,
        @Schema(description = "Nulo en la «sin declarar»", types = {"string", "null"}) String metodo,
        @Schema(description = "En el orden en que se imprimen; vacía si el tipo no se calibra")
        List<ParameterResponse> parametros,
        @Schema(description = "Los tipos que se calibran con ella, por nombre; vacía si está retirada")
        List<TypeResponse> tipos) {

    @Schema(name = "CalibrationTemplateTypeResponse")
    public record TypeResponse(UUID id, String nombre, boolean activo) {
    }

    @Schema(name = "CalibrationParameterResponse")
    public record ParameterResponse(
            UUID id,
            String nombre,
            UUID idUnidad,
            int orden,
            boolean resolucionEnCero,
            @Schema(description = "Exactitud, posiciones, repetibilidad: el orden en que se imprimen")
            List<TestResponse> pruebas) {
    }

    @Schema(name = "CalibrationTestResponse")
    public record TestResponse(
            UUID id, CalibrationShape forma, int repeticiones, BigDecimal carga, List<PointResponse> puntos) {
    }

    @Schema(name = "CalibrationPointResponse")
    public record PointResponse(
            UUID id,
            int orden,
            @Schema(description = "El valor nominal; nulo en una posición y en un punto libre, que se compara contra la"
                    + " lectura del patrón (V71)")
            BigDecimal valor,
            @Schema(description = "El nombre de la posición, solo en la prueba de posiciones") String posicion,
            BigDecimal emp,
            boolean empInterpolado) {
    }

    public static CalibrationTemplateResponse from(CalibrationTemplateDetail detalle) {
        CalibrationTemplate plantilla = detalle.plantilla();

        return new CalibrationTemplateResponse(
                plantilla.getId(), plantilla.getNombre(), plantilla.getFamilia(), plantilla.isEstadoActivo(),
                plantilla.getMetodo(),
                plantilla.getParametros().stream().map(CalibrationTemplateResponse::from).toList(),
                detalle.tipos().stream().map(tipo -> new TypeResponse(tipo.id(), tipo.nombre(), tipo.activo()))
                        .toList());
    }

    private static ParameterResponse from(CalibrationParameter parametro) {
        return new ParameterResponse(parametro.id(), parametro.nombre(), parametro.idUnidad(), parametro.orden(),
                parametro.resolucionEnCero(), parametro.pruebas().stream().map(CalibrationTemplateResponse::from).toList());
    }

    private static TestResponse from(CalibrationTest prueba) {
        return new TestResponse(prueba.id(), prueba.forma(), prueba.repeticiones(), sinCeros(prueba.carga()),
                prueba.puntos().stream().map(CalibrationTemplateResponse::from).toList());
    }

    private static PointResponse from(CalibrationPoint punto) {
        return new PointResponse(punto.id(), punto.orden(), sinCeros(punto.valor()), punto.posicion(),
                sinCeros(punto.emp()), punto.empInterpolado());
    }

    /** 0,500000 se lee 0.5 y 100,000000 se lee 100: la escala de la base no es un dato. */
    private static BigDecimal sinCeros(BigDecimal valor) {
        if (valor == null) {
            return null;
        }

        BigDecimal limpio = valor.stripTrailingZeros();

        return limpio.scale() < 0 ? limpio.setScale(0) : limpio;
    }
}

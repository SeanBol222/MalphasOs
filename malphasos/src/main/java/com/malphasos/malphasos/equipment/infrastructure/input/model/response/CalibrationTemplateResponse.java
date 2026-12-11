package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationPoint;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationShape;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTest;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** La plantilla de calibración de un tipo (V70). Sin parámetros —el tipo no se calibra— no trae método. */
@Schema(name = "CalibrationTemplateResponse")
public record CalibrationTemplateResponse(
        UUID idTipoEquipo,
        @Schema(description = "Nulo mientras la plantilla no tiene parámetros") String metodo,
        @Schema(description = "En el orden en que se imprimen; vacía si el tipo no se calibra")
        List<ParameterResponse> parametros) {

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

    public static CalibrationTemplateResponse from(CalibrationTemplate plantilla) {
        return new CalibrationTemplateResponse(
                plantilla.getIdTipoEquipo(), plantilla.getMetodo(),
                plantilla.getParametros().stream().map(CalibrationTemplateResponse::from).toList());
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

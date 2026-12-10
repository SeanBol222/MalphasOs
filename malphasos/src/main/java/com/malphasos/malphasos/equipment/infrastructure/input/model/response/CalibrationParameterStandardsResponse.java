package com.malphasos.malphasos.equipment.infrastructure.input.model.response;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Los patrones de un parámetro de calibración, por identificador: sus nombres están en el catálogo de patrones. */
@Schema(name = "CalibrationParameterStandardsResponse")
public record CalibrationParameterStandardsResponse(
        UUID idParametro,
        @Schema(description = "Vigentes y retirados; vacía si no tiene ninguno") List<UUID> patrones) {

    public static CalibrationParameterStandardsResponse from(CalibrationParameterStandards patrones) {
        return new CalibrationParameterStandardsResponse(
                patrones.getIdParametro(),
                patrones.getPatrones().stream().sorted(Comparator.comparing(UUID::toString)).toList());
    }

    public static List<CalibrationParameterStandardsResponse> fromList(List<CalibrationParameterStandards> lista) {
        return lista.stream().map(CalibrationParameterStandardsResponse::from).toList();
    }
}

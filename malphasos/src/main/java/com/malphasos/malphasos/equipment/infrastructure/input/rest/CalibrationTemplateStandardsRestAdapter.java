package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationParameterStandardsCommand;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.AssignCalibrationParameterStandardsRequest;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.CalibrationParameterStandardsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Con qué equipos patrón se calibra cada parámetro de una calibración (V70; por calibración desde V75, antes por
 * tipo), con las autoridades de equipos.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "CalibrationTemplate", description = "Calibraciones del catalogo")
public class CalibrationTemplateStandardsRestAdapter {

    private final CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort;

    @Operation(summary = "Listar los patrones de cada parametro de una calibracion",
            description = "Una entrada por parametro vigente, en su orden, aunque no tenga ningun patron.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/v1/api/calibration-templates/{id}/reference-standards")
    public List<CalibrationParameterStandardsResponse> getAll(@PathVariable UUID id) {
        return CalibrationParameterStandardsResponse.fromList(
                calibrationParameterStandardsServicePort.standardsOfCalibration(id));
    }

    @Operation(summary = "Fijar los patrones de un parametro de una calibracion",
            description = "La lista entera. Vacia, los quita todos. Un patron retirado no se anade, pero el que ya"
                    + " estaba puede quedarse.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @PatchMapping("/v1/api/calibration-templates/{id}/parameters/{idParametro}/reference-standards")
    public CalibrationParameterStandardsResponse assign(
            @PathVariable UUID id,
            @PathVariable UUID idParametro,
            @Valid @RequestBody AssignCalibrationParameterStandardsRequest request) {
        return CalibrationParameterStandardsResponse.from(calibrationParameterStandardsServicePort.assign(
                new AssignCalibrationParameterStandardsCommand(id, idParametro, request.patrones())));
    }
}

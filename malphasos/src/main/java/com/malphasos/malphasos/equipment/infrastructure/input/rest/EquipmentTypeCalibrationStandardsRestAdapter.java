package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationParameterStandardsServicePort;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.CalibrationParameterStandardsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Con qué equipos patrón se calibra cada parámetro de la calibración de un tipo (V70), con las autoridades de
 * equipos. Solo se lee aquí (V75): se fijan en {@code /calibration-templates/{id}/parameters/…}.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "EquipmentType", description = "Gestion de tipos de equipo")
public class EquipmentTypeCalibrationStandardsRestAdapter {

    private final CalibrationParameterStandardsServicePort calibrationParameterStandardsServicePort;

    @Operation(summary = "Listar los patrones de cada parametro de calibracion de un tipo de equipo",
            description = "Una entrada por parametro vigente, en su orden, aunque no tenga ningun patron; vacia si el"
                    + " tipo no se calibra.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/v1/api/equipment-types/{id}/calibration-template/reference-standards")
    public List<CalibrationParameterStandardsResponse> getAll(@PathVariable UUID id) {
        return CalibrationParameterStandardsResponse.fromList(calibrationParameterStandardsServicePort.standardsOf(id));
    }
}

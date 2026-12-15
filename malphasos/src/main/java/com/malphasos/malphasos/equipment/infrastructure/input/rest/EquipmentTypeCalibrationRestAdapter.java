package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.CalibrationTemplateResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * La calibración con que se calibra un tipo de equipo (V70; compartida desde V75). Solo se lee aquí: el reporte, la
 * orden y la captura conocen el tipo y no la calibración (E9). Se declara en {@code /calibration-templates}.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "EquipmentType", description = "Gestion de tipos de equipo")
public class EquipmentTypeCalibrationRestAdapter {

    private final CalibrationTemplateServicePort calibrationTemplateServicePort;

    @Operation(summary = "Obtener la calibracion de un tipo de equipo",
            description = "Responde 200 con la calibracion «sin declarar» —id, nombre, familia y metodo nulos, activa"
                    + " en falso y las listas vacias— si el tipo no se calibra.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/v1/api/equipment-types/{id}/calibration-template")
    public CalibrationTemplateResponse get(@PathVariable UUID id) {
        return CalibrationTemplateResponse.from(calibrationTemplateServicePort.detailOfType(id));
    }
}

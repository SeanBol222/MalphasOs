package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.DeclareCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.DeclareCalibrationTemplateRequest;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.CalibrationTemplateResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * La plantilla de calibración de un tipo de equipo (V70). Un sub-recurso del tipo, como sus protocolos y los
 * patrones de sus verificaciones, y con las mismas autoridades: quien administra el catálogo de equipos
 * decide cómo se calibra cada tipo.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "EquipmentType", description = "Gestion de tipos de equipo")
public class EquipmentTypeCalibrationRestAdapter {

    private final CalibrationTemplateServicePort calibrationTemplateServicePort;

    @Operation(summary = "Obtener la plantilla de calibracion de un tipo de equipo",
            description = "Responde 200 con una plantilla vacia, sin metodo ni parametros, si el tipo no se calibra.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/v1/api/equipment-types/{id}/calibration-template")
    public CalibrationTemplateResponse get(@PathVariable UUID id) {
        return CalibrationTemplateResponse.from(calibrationTemplateServicePort.templateOf(id));
    }

    @Operation(summary = "Declarar la plantilla de calibracion de un tipo de equipo",
            description = "La plantilla entera: lo que se envia es lo que queda. Un parametro enviado con su"
                    + " identificador se conserva; una prueba, mientras sea de la misma forma; un punto, solo si es"
                    + " identico a uno de antes. Una lista de parametros vacia la retira.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @PatchMapping("/v1/api/equipment-types/{id}/calibration-template")
    public CalibrationTemplateResponse declare(
            @PathVariable UUID id, @Valid @RequestBody DeclareCalibrationTemplateRequest request) {
        return CalibrationTemplateResponse.from(calibrationTemplateServicePort.declare(
                new DeclareCalibrationTemplateCommand(id, request.metodo(), request.toDrafts())));
    }
}

package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationTemplateTypesCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CopyCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CreateCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.DeclareCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.RetireCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.AssignCalibrationTemplateTypesRequest;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.CopyCalibrationTemplateRequest;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.CreateCalibrationTemplateRequest;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.DeclareCalibrationTemplateRequest;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.CalibrationTemplateResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.CalibrationTemplateSummaryResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.EquipmentTypeForCalibrationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Las calibraciones del catálogo (V75): se definen una vez y se les asocian tipos de equipo. Con las autoridades
 * del catálogo de equipos, una por operación: leer es {@code equipment.read} y escribir, {@code equipment.write}.
 *
 * <p>La lista de tipos para asociar ({@code GET /equipment-types}) exige {@code equipment.write} aunque sea una
 * lectura: cuenta los borradores de calibración abiertos de todos los clientes, y la cuenta de un cliente tiene
 * {@code equipment.read}.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/api/calibration-templates")
@Tag(name = "CalibrationTemplate", description = "Calibraciones del catalogo")
public class CalibrationTemplateRestAdapter {

    private final CalibrationTemplateServicePort calibrationTemplateServicePort;

    @Operation(summary = "Listar las calibraciones vigentes", description = "Por familia y por nombre.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping
    public List<CalibrationTemplateSummaryResponse> getAll() {
        return calibrationTemplateServicePort.list().stream().map(CalibrationTemplateSummaryResponse::from).toList();
    }

    @Operation(summary = "Crear una calibracion",
            description = "Nace sin tipos. La familia no cambia despues: decide que unidades y que pruebas caben.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @PostMapping
    public ResponseEntity<CalibrationTemplateResponse> create(
            @Valid @RequestBody CreateCalibrationTemplateRequest request) {
        CalibrationTemplateResponse creada = CalibrationTemplateResponse.from(calibrationTemplateServicePort.create(
                new CreateCalibrationTemplateCommand(
                        request.nombre(), request.familia(), request.metodo(), request.toDrafts())));

        return ResponseEntity.status(HttpStatus.CREATED).body(creada);
    }

    @Operation(summary = "Listar los tipos vigentes para asociarlos a una calibracion",
            description = "Con la calibracion de cada uno y sus borradores de calibracion abiertos con datos.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @GetMapping("/equipment-types")
    public List<EquipmentTypeForCalibrationResponse> typesForAssignment() {
        return calibrationTemplateServicePort.typesForAssignment().stream()
                .map(EquipmentTypeForCalibrationResponse::from).toList();
    }

    @Operation(summary = "Obtener una calibracion", description = "Tambien retirada, con activa en falso.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/{id}")
    public CalibrationTemplateResponse getById(@PathVariable UUID id) {
        return CalibrationTemplateResponse.from(calibrationTemplateServicePort.get(id));
    }

    @Operation(summary = "Declarar una calibracion",
            description = "Entera: lo que se envia es lo que queda. Un parametro enviado con su identificador se"
                    + " conserva; una prueba, mientras sea de la misma forma; un punto, solo si es identico a uno de"
                    + " antes. La lista de parametros no puede ir vacia.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @PatchMapping("/{id}")
    public CalibrationTemplateResponse declare(
            @PathVariable UUID id, @Valid @RequestBody DeclareCalibrationTemplateRequest request) {
        return CalibrationTemplateResponse.from(calibrationTemplateServicePort.declare(
                new DeclareCalibrationTemplateCommand(id, request.nombre(), request.metodo(), request.toDrafts())));
    }

    @Operation(summary = "Retirar una calibracion",
            description = "Sus tipos dejan de calibrarse. No se retira si alguno tiene borradores de calibracion"
                    + " abiertos con datos.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retire(@PathVariable UUID id) {
        calibrationTemplateServicePort.retire(new RetireCalibrationTemplateCommand(id));
    }

    @Operation(summary = "Duplicar una calibracion",
            description = "Otra calibracion con otro nombre, la misma familia, los mismos parametros y sus patrones"
                    + " admitidos, y sin tipos.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @PostMapping("/{id}/copies")
    public ResponseEntity<CalibrationTemplateResponse> copy(
            @PathVariable UUID id, @Valid @RequestBody CopyCalibrationTemplateRequest request) {
        CalibrationTemplateResponse copia = CalibrationTemplateResponse.from(
                calibrationTemplateServicePort.copy(new CopyCalibrationTemplateCommand(id, request.nombre())));

        return ResponseEntity.status(HttpStatus.CREATED).body(copia);
    }

    @Operation(summary = "Fijar los tipos que se calibran con una calibracion",
            description = "La lista entera, sin repetidos. Un tipo que estaba en otra calibracion se mueve a esta.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @PatchMapping("/{id}/equipment-types")
    public CalibrationTemplateResponse assignTypes(
            @PathVariable UUID id, @Valid @RequestBody AssignCalibrationTemplateTypesRequest request) {
        return CalibrationTemplateResponse.from(calibrationTemplateServicePort.assignTypes(
                new AssignCalibrationTemplateTypesCommand(id, request.tipos())));
    }
}

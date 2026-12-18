package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import com.malphasos.malphasos.equipment.application.ports.input.ClientEquipmentServicePort;
import com.malphasos.malphasos.client.infrastructure.input.security.ReadScopeResolver;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.DecommissionClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RegisterClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RelocateClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.RelocateManyClientEquipmentCommand;
import com.malphasos.malphasos.equipment.application.model.clientEquipment.RelocationOutcome;
import com.malphasos.malphasos.equipment.infrastructure.input.errors.EquipmentErrorCatalog;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.RelocateManyRequest;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.RelocateManyResponse;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.UpdateClientEquipmentCommand;
import com.malphasos.malphasos.equipment.infrastructure.input.mapper.EquipmentRestMapper;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.ClientEquipmentRegisterRequest;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.ClientEquipmentUpdateRequest;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.ClientEquipmentResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.ClientEquipmentUsageResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.ClientEquipmentIdentityRequest;
import com.malphasos.malphasos.equipment.application.model.clientEquipment.ClientEquipmentUsage;
import com.malphasos.malphasos.equipment.application.services.clientEquipment.commands.CorrectClientEquipmentCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * API del inventario de equipos de los clientes.
 *
 * <p>El alta cuelga de la ruta del área de servicio, porque una unidad siempre está instalada en
 * alguna. El traslado tiene ruta propia: es el hecho que más importa de una unidad, porque cambia
 * quién responde por ella.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/api")
@Tag(name = "ClientEquipment", description = "Inventario de equipos de los clientes")
public class ClientEquipmentRestAdapter {

    private final ClientEquipmentServicePort clientEquipmentServicePort;
    private final EquipmentRestMapper mapper;

    /**
     * Traduce quién llama a un alcance de lectura.
     *
     * <p>Vive en {@code client} y se usa desde aquí: este módulo ya dependía de aquel, y duplicar el
     * resolutor habría significado dos sitios donde decidir quién ve qué.
     */
    private final ReadScopeResolver readScopeResolver;

    @Operation(summary = "Inventario de un area de servicio")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/service-areas/{idAreaServicio}/equipments")
    public List<ClientEquipmentResponse> getByServiceArea(
            @Parameter(description = "Identificador del area") @PathVariable UUID idAreaServicio,
            Authentication autenticacion) {

        return mapper.toClientEquipmentList(clientEquipmentServicePort.findByServiceArea(
                idAreaServicio, readScopeResolver.scopeFor(autenticacion)));
    }

    @Operation(summary = "Incorporar una unidad al inventario de un area",
            description = "El area debe estar activa y el modelo no puede estar retirado. Sin serie, la "
                    + "unidad recibe una provisional.")
    @PreAuthorize("hasAuthority('equipment.assign')")
    @PostMapping("/service-areas/{idAreaServicio}/equipments")
    public ResponseEntity<ClientEquipmentResponse> register(
            @PathVariable UUID idAreaServicio,
            @Valid @RequestBody ClientEquipmentRegisterRequest request) {

        ClientEquipmentResponse creada = mapper.toResponse(clientEquipmentServicePort.register(
                new RegisterClientEquipmentCommand(
                        request.serie(),
                        request.idModelo(),
                        idAreaServicio,
                        request.numeroInventario(),
                        request.fechaCompra(),
                        request.valorCompra(),
                        request.proveedor())));

        return ResponseEntity.status(HttpStatus.CREATED).body(creada);
    }

    @Operation(summary = "Listar todas las unidades")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/client-equipments")
    public List<ClientEquipmentResponse> getAll(Authentication autenticacion) {
        return mapper.toClientEquipmentList(
                clientEquipmentServicePort.findAll(readScopeResolver.scopeFor(autenticacion)));
    }

    @Operation(summary = "Obtener una unidad por su identificador")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/client-equipments/{id}")
    public ClientEquipmentResponse getById(@PathVariable UUID id, Authentication autenticacion) {
        return mapper.toResponse(
                clientEquipmentServicePort.findById(id, readScopeResolver.scopeFor(autenticacion)));
    }

    @Operation(summary = "Corregir los datos de compra de una unidad",
            description = "Los campos ausentes conservan su valor. La serie solo se acepta en una unidad con "
                    + "serie provisional, para poner la real.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @PatchMapping("/client-equipments/{id}")
    public ClientEquipmentResponse update(
            @PathVariable UUID id, @Valid @RequestBody ClientEquipmentUpdateRequest request) {

        return mapper.toResponse(clientEquipmentServicePort.update(new UpdateClientEquipmentCommand(
                id, request.numeroInventario(), request.fechaCompra(), request.valorCompra(),
                request.proveedor(), request.serie())));
    }

    @Operation(summary = "Que cita a una unidad",
            description = "Reportes, foto e intervenciones externas, tambien retirados. Si nada la cita, su modelo"
                    + " y su serie se pueden corregir.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/client-equipments/{id}/usage")
    public ClientEquipmentUsageResponse usage(@PathVariable UUID id, Authentication autenticacion) {
        var alcance = readScopeResolver.scopeFor(autenticacion);
        ClientEquipmentUsage uso = clientEquipmentServicePort.usageOf(id, alcance);

        return new ClientEquipmentUsageResponse(uso.reportes(), uso.intervencionesExternas(), uso.foto(),
                uso.corregible(), clientEquipmentServicePort.findById(id, alcance).getIdModelo());
    }

    @Operation(summary = "Corregir el modelo y la serie de una unidad que nada cita",
            description = "Solo si no tiene reportes, foto ni intervenciones externas, ni retiradas; si no, 409."
                    + " Una serie vacia deja la provisional. Una serie repetida en ese modelo, 409.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @PatchMapping("/client-equipments/{id}/identity")
    public ClientEquipmentResponse correct(
            @PathVariable UUID id, @Valid @RequestBody ClientEquipmentIdentityRequest request) {

        return mapper.toResponse(clientEquipmentServicePort.correct(
                new CorrectClientEquipmentCommand(id, request.idModelo(), request.serie())));
    }

    @Operation(summary = "Trasladar una unidad a otra area de servicio",
            description = "El area de destino debe estar activa y pertenecer al mismo cliente que "
                    + "la unidad. Entre sedes de ese cliente si se puede; cruzar de cliente "
                    + "responde 409.")
    @PreAuthorize("hasAuthority('equipment.assign')")
    @PatchMapping("/client-equipments/{id}/service-area/{idAreaServicio}")
    public ClientEquipmentResponse relocate(
            @PathVariable UUID id, @PathVariable UUID idAreaServicio) {

        return mapper.toResponse(clientEquipmentServicePort.relocate(
                new RelocateClientEquipmentCommand(id, idAreaServicio)));
    }

    @Operation(summary = "Trasladar varias unidades a un area de servicio",
            description = "Equipo por equipo, con las reglas del traslado de uno: el que no existe, es de otro "
                    + "cliente o esta en una orden sin ejecutar vuelve en rechazados, y los demas se trasladan. "
                    + "Responde 200 aunque se rechacen todos. Un area de destino inexistente responde 404; una "
                    + "cerrada, o una lista vacia, de mas de 500 o con repetidos, 400.")
    @PreAuthorize("hasAuthority('equipment.assign')")
    @PatchMapping("/client-equipments/service-area/{idAreaServicio}")
    public RelocateManyResponse relocateMany(
            @PathVariable UUID idAreaServicio, @Valid @RequestBody RelocateManyRequest request) {

        RelocationOutcome resultado = clientEquipmentServicePort.relocateMany(
                new RelocateManyClientEquipmentCommand(request.idsEquipos(), idAreaServicio));

        return new RelocateManyResponse(resultado.trasladados(), resultado.rechazados().stream()
                .map(rechazo -> {
                    EquipmentErrorCatalog error = errorDe(rechazo.motivo());
                    return new RelocateManyResponse.Rejected(rechazo.idEquipo(), error.getCode(), error.getMessage());
                })
                .toList());
    }

    /** El código de cada rechazo es el mismo que respondería el traslado de ese equipo solo. */
    private static EquipmentErrorCatalog errorDe(RelocationOutcome.Reason motivo) {
        return switch (motivo) {
            case NOT_FOUND -> EquipmentErrorCatalog.CLIENT_EQUIPMENT_NOT_FOUND;
            case CROSS_CLIENT -> EquipmentErrorCatalog.CROSS_CLIENT_RELOCATION;
            case IN_UNEXECUTED_WORK_ORDER -> EquipmentErrorCatalog.RELOCATION_DURING_WORK_ORDER;
        };
    }

    @Operation(summary = "Dar de baja una unidad", description = "No la borra: la deja inactiva.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @DeleteMapping("/client-equipments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decommission(@PathVariable UUID id) {
        clientEquipmentServicePort.decommission(new DecommissionClientEquipmentCommand(id));
    }
}

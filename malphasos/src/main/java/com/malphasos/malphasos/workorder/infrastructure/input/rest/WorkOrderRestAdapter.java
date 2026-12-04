package com.malphasos.malphasos.workorder.infrastructure.input.rest;

import com.malphasos.malphasos.workorder.application.ports.input.WorkOrderServicePort;
import com.malphasos.malphasos.client.infrastructure.input.security.ReadScopeResolver;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import com.malphasos.malphasos.workorder.application.services.workOrder.commands.AddEquipmentToWorkOrderCommand;
import com.malphasos.malphasos.workorder.application.services.workOrder.commands.AssignWorkOrderCommand;
import com.malphasos.malphasos.workorder.application.services.workOrder.commands.EntrustWorkOrderCommand;
import com.malphasos.malphasos.workorder.application.services.workOrder.commands.CancelWorkOrderCommand;
import com.malphasos.malphasos.workorder.application.services.workOrder.commands.ExecuteWorkOrderCommand;
import com.malphasos.malphasos.workorder.application.services.workOrder.commands.RemoveEquipmentFromWorkOrderCommand;
import com.malphasos.malphasos.workorder.application.services.workOrder.commands.ScheduleWorkOrderCommand;
import com.malphasos.malphasos.workorder.application.services.workOrder.commands.StartWorkOrderCommand;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import com.malphasos.malphasos.workorder.infrastructure.input.mapper.WorkOrderRestMapper;
import com.malphasos.malphasos.workorder.infrastructure.input.model.request.WorkOrderEquipmentRequest;
import com.malphasos.malphasos.workorder.infrastructure.input.model.request.WorkOrderScheduleRequest;
import com.malphasos.malphasos.workorder.infrastructure.input.model.response.WorkOrderResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API de las órdenes de trabajo.
 *
 * <p><b>No hay operación de cambio general.</b> Una orden no se «edita»: se le añaden o quitan
 * equipos, se le asigna un ingeniero y avanza de estado. Cada uno es un hecho distinto, con su
 * ruta, su autoridad y su evento — y por eso el módulo no expone un {@code PATCH} sobre la orden
 * entera que los confundiría a todos.
 *
 * <p>Las tres autoridades del realm se reparten según lo que cada operación significa: consultar es
 * {@code work-order.read}, planificar —programar, cambiar el alcance, cancelar y avanzar— es
 * {@code work-order.write}, y poner la orden en manos de alguien es {@code work-order.assign}. Que
 * asignar tenga la suya es lo que permite que un coordinador reparta trabajo sin poder alterar lo
 * que se va a hacer.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/api/work-orders")
@Tag(name = "WorkOrder", description = "Mantenimientos programados y su alcance")
public class WorkOrderRestAdapter {

    private final WorkOrderServicePort workOrderServicePort;
    private final WorkOrderRestMapper mapper;

    /** Traduce quién llama a un alcance de lectura. Ver {@code ClientRestAdapter}. */
    private final ReadScopeResolver readScopeResolver;

    @Operation(summary = "Listar ordenes de trabajo",
            description = "Los parametros filtran por cliente, sede, ingeniero o equipo, y solo se admite "
                    + "uno a la vez. La excepcion es la agenda: desde y hasta, que van juntos, devuelven "
                    + "las ordenes de ese periodo ordenadas por fecha y se combinan con el ingeniero.")
    @PreAuthorize("hasAuthority('work-order.read')")
    @GetMapping
    public List<WorkOrderResponse> getAll(
            @Parameter(description = "Filtra por cliente") @RequestParam(required = false) UUID idCliente,
            @Parameter(description = "Filtra por sede") @RequestParam(required = false) UUID idSede,
            @Parameter(description = "Filtra por ingeniero asignado") @RequestParam(required = false) UUID idIngeniero,
            @Parameter(description = "Filtra por equipo incluido en el alcance") @RequestParam(required = false) UUID idEquipoCliente,
            @Parameter(description = "Primer dia del periodo, incluido. Va con hasta")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @Parameter(description = "Ultimo dia del periodo, incluido. Va con desde")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            Authentication autenticacion) {

        ReadScope alcance = readScopeResolver.scopeFor(autenticacion);

        // La agenda va primero: es la unica combinacion que se admite, con el ingeniero y con nada mas.
        if (desde != null || hasta != null) {
            if (idCliente != null || idSede != null || idEquipoCliente != null) {
                throw new IllegalArgumentException(
                        "Un periodo solo se combina con el ingeniero, no con cliente, sede ni equipo");
            }

            return responder(workOrderServicePort.findInPeriod(desde, hasta, idIngeniero, alcance));
        }

        long filtros = java.util.stream.Stream
                .of(idCliente, idSede, idIngeniero, idEquipoCliente)
                .filter(java.util.Objects::nonNull)
                .count();

        if (filtros > 1) {
            throw new IllegalArgumentException(
                    "Solo se admite un filtro a la vez, y se recibieron " + filtros);
        }

        if (idCliente != null) {
            return responder(workOrderServicePort.findByClient(idCliente, alcance));
        }
        if (idSede != null) {
            return responder(workOrderServicePort.findByHeadquarter(idSede, alcance));
        }
        if (idIngeniero != null) {
            return responder(workOrderServicePort.findByEngineer(idIngeniero, alcance));
        }
        if (idEquipoCliente != null) {
            return responder(workOrderServicePort.findByEquipment(idEquipoCliente, alcance));
        }

        return responder(workOrderServicePort.findAll(alcance));
    }

    /**
     * Una orden con sus equipos, que desde V50 son sus reportes activos, y con su documento: es la ficha.
     * No pasa por el listado, que desde el 2026-12-04 no lo lleva.
     */
    private WorkOrderResponse responder(WorkOrder orden) {
        return mapper.toResponse(orden, workOrderServicePort.equipmentOf(List.of(orden.getId()))
                .getOrDefault(orden.getId(), List.of()));
    }

    /** Varias, con los equipos de todas en una sola consulta: el listado y la agenda piden decenas. */
    private List<WorkOrderResponse> responder(List<WorkOrder> ordenes) {
        return mapper.toList(ordenes, workOrderServicePort.equipmentOf(ordenes.stream().map(WorkOrder::getId).toList()));
    }

    @Operation(summary = "Obtener una orden por su identificador")
    @PreAuthorize("hasAuthority('work-order.read')")
    @GetMapping("/{id}")
    public WorkOrderResponse getById(@PathVariable UUID id, Authentication autenticacion) {
        return responder(workOrderServicePort.findById(id, readScopeResolver.scopeFor(autenticacion)));
    }

    @Operation(summary = "Programar un mantenimiento",
            description = "La orden nace creada, sin ingeniero y sin equipos. "
                    + "El cliente y la sede deben estar activos, y la sede ser de ese cliente.")
    @PreAuthorize("hasAuthority('work-order.write')")
    @PostMapping
    public ResponseEntity<WorkOrderResponse> schedule(
            @Valid @RequestBody WorkOrderScheduleRequest request) {

        WorkOrderResponse creada = responder(workOrderServicePort.schedule(
                new ScheduleWorkOrderCommand(
                        request.idCliente(),
                        request.idSede(),
                        request.fechaMantenimiento(),
                        request.periodicidad(),
                        request.tipoServicio(),
                        Boolean.TRUE.equals(request.garantia()),
                        request.idSupervisor())));

        return ResponseEntity.status(HttpStatus.CREATED).body(creada);
    }

    @Operation(summary = "Anadir un equipo a la orden",
            description = "Abre su reporte en borrador, que no se rellena hasta que la orden empiece. "
                    + "El equipo debe estar activo, en un area abierta de la sede de la orden.")
    @PreAuthorize("hasAuthority('work-order.write')")
    @PostMapping("/{id}/equipments")
    public ResponseEntity<WorkOrderResponse> addEquipment(
            @PathVariable UUID id, @Valid @RequestBody WorkOrderEquipmentRequest request) {

        WorkOrderResponse actualizada = responder(workOrderServicePort.addEquipment(
                new AddEquipmentToWorkOrderCommand(id, request.idEquipoCliente())));

        return ResponseEntity.status(HttpStatus.CREATED).body(actualizada);
    }

    @Operation(summary = "Sacar un equipo de la orden",
            description = "Retira su reporte en borrador. Uno con el reporte cerrado no sale: se sustituye.")
    @PreAuthorize("hasAuthority('work-order.write')")
    @DeleteMapping("/{id}/equipments/{idEquipoCliente}")
    public WorkOrderResponse removeEquipment(
            @PathVariable UUID id, @PathVariable UUID idEquipoCliente) {

        return responder(workOrderServicePort.removeEquipment(
                new RemoveEquipmentFromWorkOrderCommand(id, idEquipoCliente)));
    }

    @Operation(summary = "Poner la orden en manos de un ingeniero",
            description = "La persona debe estar activa y ser de tipo ingeniero.")
    @PreAuthorize("hasAuthority('work-order.assign')")
    @PatchMapping("/{id}/engineer/{idIngeniero}")
    public WorkOrderResponse assign(@PathVariable UUID id, @PathVariable UUID idIngeniero) {
        return responder(
                workOrderServicePort.assign(new AssignWorkOrderCommand(id, idIngeniero)));
    }

    @Operation(summary = "Dejar la orden a cargo de un supervisor del cliente",
            description = "La persona debe supervisar hoy al cliente de la orden (V63). Se cambia mientras la "
                    + "orden no este ejecutada; una ejecutada sin supervisor lo recibe una vez.")
    @PreAuthorize("hasAuthority('work-order.write')")
    @PatchMapping("/{id}/supervisor/{idSupervisor}")
    public WorkOrderResponse entrust(@PathVariable UUID id, @PathVariable UUID idSupervisor) {
        return responder(workOrderServicePort.entrust(new EntrustWorkOrderCommand(id, idSupervisor)));
    }

    @Operation(summary = "Arrancar el trabajo",
            description = "Exige ingeniero asignado, al menos un equipo en la orden y, si el cliente tiene "
                    + "supervisores, el de la orden.")
    @PreAuthorize("hasAuthority('work-order.write')")
    @PatchMapping("/{id}/start")
    public WorkOrderResponse start(@PathVariable UUID id) {
        return responder(workOrderServicePort.start(new StartWorkOrderCommand(id)));
    }

    @Operation(summary = "Dar el trabajo por terminado",
            description = "Exige el reporte de cada equipo cerrado, y congela la orden: desde aqui no admite "
                    + "cambios de equipos ni de ingeniero.")
    @PreAuthorize("hasAuthority('work-order.write')")
    @PatchMapping("/{id}/execute")
    public WorkOrderResponse execute(@PathVariable UUID id) {
        return responder(workOrderServicePort.execute(new ExecuteWorkOrderCommand(id)));
    }

    @Operation(summary = "Cancelar una orden",
            description = "No la borra: la deja inactiva. No es lo mismo que ejecutarla.")
    @PreAuthorize("hasAuthority('work-order.write')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable UUID id) {
        workOrderServicePort.cancel(new CancelWorkOrderCommand(id));
    }
}

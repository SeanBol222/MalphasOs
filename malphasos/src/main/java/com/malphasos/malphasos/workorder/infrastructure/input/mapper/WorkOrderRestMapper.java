package com.malphasos.malphasos.workorder.infrastructure.input.mapper;

import com.malphasos.malphasos.client.application.model.HeadquarterLocation;
import com.malphasos.malphasos.client.application.ports.input.HeadquarterLocationPort;
import com.malphasos.malphasos.workorder.application.ports.output.WorkOrderReportsPort;
import com.malphasos.malphasos.workorder.domain.workOrder.WorkOrder;
import com.malphasos.malphasos.workorder.infrastructure.input.model.response.WorkOrderDocumentResponse;
import com.malphasos.malphasos.workorder.infrastructure.input.model.response.WorkOrderEquipmentResponse;
import com.malphasos.malphasos.workorder.infrastructure.input.model.response.WorkOrderResponse;
import com.malphasos.malphasos.person.application.ports.input.PersonCommunicationPort;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Traduce el agregado a la respuesta del API, solo en esa dirección.
 *
 * <p>A mano y no con MapStruct porque la respuesta junta dos fuentes: la orden y, desde {@code V50}, sus
 * reportes activos, que son sus equipos. Quien llama los pide aparte y se los pasa.
 *
 * <p><b>Un listado no lleva el documento congelado</b> (2026-12-04): ninguna pantalla que lista lo pinta, y
 * con 2809 órdenes ejecutadas eran unos 2,5 MB que el listado de órdenes descargaba sin usar. De él solo
 * hacía falta la fecha de ejecución, que va aparte. Y cada orden trae el nombre de su cliente y de su sede,
 * con los de todas en una consulta: la pantalla pedía antes cada sede por separado.
 */
@Component
@RequiredArgsConstructor
public class WorkOrderRestMapper {

    /**
     * El nombre del ingeniero (2026-11-02): quien lee la orden —el supervisor del cliente— no tiene
     * {@code person.read}, y sin él la pantalla no podía nombrarlo.
     */
    private final PersonCommunicationPort personCommunicationPort;

    private final HeadquarterLocationPort headquarterLocationPort;

    /** Una orden sola, con su documento: es la ficha de la orden. */
    public WorkOrderResponse toResponse(WorkOrder orden, List<WorkOrderReportsPort.ActiveReport> reportes) {
        return toResponse(orden, reportes, nombresDe(List.of(orden)), sedesDe(List.of(orden)), true);
    }

    private WorkOrderResponse toResponse(
            WorkOrder orden,
            List<WorkOrderReportsPort.ActiveReport> reportes,
            Map<UUID, String> nombres,
            Map<UUID, HeadquarterLocation> sedes,
            boolean conDocumento) {
        List<WorkOrderEquipmentResponse> equipos = reportes.stream()
                .map(reporte -> new WorkOrderEquipmentResponse(reporte.idEquipoCliente(), reporte.idReporte()))
                .toList();
        HeadquarterLocation sede = sedes.get(orden.getIdSede());

        return WorkOrderResponse.builder()
                .id(orden.getId())
                .numero(orden.numero())
                .idCliente(orden.getIdCliente())
                .nombreCliente(sede == null ? null : sede.cliente())
                .idSede(orden.getIdSede())
                .nombreSede(sede == null ? null : sede.sede())
                .fechaMantenimiento(orden.getFechaMantenimiento())
                .fechaEjecucion(orden.getDocumento() == null ? null : orden.getDocumento().fechaEjecucion())
                .periodicidad(orden.getPeriodicidad())
                .tipoServicio(orden.getTipoServicio())
                .garantia(orden.isGarantia())
                .estadoEjecucion(orden.getEstadoEjecucion())
                .idIngeniero(orden.getIdIngeniero())
                .nombreIngeniero(orden.getIdIngeniero() == null ? null : nombres.get(orden.getIdIngeniero()))
                .idSupervisor(orden.getIdSupervisor())
                .nombreSupervisor(orden.getIdSupervisor() == null ? null : nombres.get(orden.getIdSupervisor()))
                .equipos(equipos)
                .estadoActivo(orden.isEstadoActivo())
                .documento(!conDocumento || orden.getDocumento() == null
                        ? null
                        : WorkOrderDocumentResponse.from(orden.getDocumento()))
                .documentoTardio(orden.isDocumentoTardio())
                .build();
    }

    /** Un listado, sin el documento de cada orden. */
    public List<WorkOrderResponse> toList(
            List<WorkOrder> ordenes, Map<UUID, List<WorkOrderReportsPort.ActiveReport>> reportes) {

        Map<UUID, String> nombres = nombresDe(ordenes);
        Map<UUID, HeadquarterLocation> sedes = sedesDe(ordenes);

        return ordenes.stream()
                .map(orden -> toResponse(
                        orden, reportes.getOrDefault(orden.getId(), List.of()), nombres, sedes, false))
                .toList();
    }

    /** La sede y el cliente de todas las órdenes en una consulta, y no una por orden. */
    private Map<UUID, HeadquarterLocation> sedesDe(List<WorkOrder> ordenes) {
        return headquarterLocationPort.locate(ordenes.stream()
                .map(WorkOrder::getIdSede)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
    }

    /** Los ingenieros y los supervisores de todas las órdenes en una consulta, y no una por orden. */
    private Map<UUID, String> nombresDe(List<WorkOrder> ordenes) {
        return personCommunicationPort.namesOf(ordenes.stream()
                .flatMap(orden -> Stream.of(orden.getIdIngeniero(), orden.getIdSupervisor()))
                .filter(Objects::nonNull)
                .toList());
    }
}

package com.malphasos.malphasos.workorder.infrastructure.input.model.response;

import com.malphasos.malphasos.workorder.domain.workOrder.ExecutionState;
import com.malphasos.malphasos.workorder.domain.workOrder.Periodicity;
import com.malphasos.malphasos.workorder.domain.workOrder.ServiceType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.Builder;

/** Una orden de trabajo con su alcance. */
@Builder
@Schema(name = "WorkOrderResponse")
public record WorkOrderResponse(
        UUID id,
        @Schema(description = "Los seis primeros caracteres del identificador, en mayusculas", example = "4F2A9C")
        String numero,
        UUID idCliente,
        @Schema(description = "La razon social del cliente, para que un listado la pinte sin pedir los clientes "
                + "(2026-12-04)")
        String nombreCliente,
        UUID idSede,
        @Schema(description = "El nombre de la sede, para que un listado lo pinte sin pedir cada sede (2026-12-04)")
        String nombreSede,
        LocalDate fechaMantenimiento,
        @Schema(description = "El dia en que se ejecuto, en la zona de la empresa: lo dice el documento congelado. "
                + "Nula mientras no se ha ejecutado y en las congeladas tarde")
        LocalDate fechaEjecucion,
        @Schema(description = "Nula en un correctivo (V69)") Periodicity periodicidad,
        ServiceType tipoServicio,
        @Schema(description = "Un correctivo en garantia") boolean garantia,
        ExecutionState estadoEjecucion,
        @Schema(description = "Nulo mientras la orden esta creada pero sin asignar")
        UUID idIngeniero,
        @Schema(description = "El nombre del ingeniero, para que quien lee la orden lo nombre sin leer "
                + "personas (2026-11-02); nulo sin ingeniero")
        String nombreIngeniero,
        @Schema(description = "El supervisor del cliente que responde por la orden y la aprueba (V63); nulo si "
                + "el cliente no tiene o aun no se ha escogido entre varios")
        UUID idSupervisor,
        @Schema(description = "Su nombre; nulo sin supervisor")
        String nombreSupervisor,
        List<WorkOrderEquipmentResponse> equipos,
        boolean estadoActivo,
        @Schema(description = "Lo que la orden era al ejecutarse (V49). Nulo mientras no se ha ejecutado, y "
                + "siempre en los listados: solo lo trae la ficha de una orden (2026-12-04)")
        WorkOrderDocumentResponse documento,
        @Schema(description = "El documento se compuso despues de ejecutarla, con los datos de ese dia")
        boolean documentoTardio) {
}

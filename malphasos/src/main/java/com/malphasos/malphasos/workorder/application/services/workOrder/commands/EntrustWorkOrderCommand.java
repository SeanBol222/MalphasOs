package com.malphasos.malphasos.workorder.application.services.workOrder.commands;

import java.util.UUID;

/** Deja la orden a cargo de un supervisor del cliente (V63). */
public record EntrustWorkOrderCommand(UUID id, UUID idSupervisor) {
}

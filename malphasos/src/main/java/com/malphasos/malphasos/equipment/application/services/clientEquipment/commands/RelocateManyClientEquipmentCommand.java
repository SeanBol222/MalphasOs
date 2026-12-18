package com.malphasos.malphasos.equipment.application.services.clientEquipment.commands;

import java.util.List;
import java.util.UUID;

/** Traslada varias unidades a la misma área de servicio (2026-12-18). */
public record RelocateManyClientEquipmentCommand(List<UUID> idsEquipos, UUID idAreaServicio) {
}

package com.malphasos.malphasos.equipment.application.services.clientEquipment.commands;

import java.util.UUID;

/**
 * Corrige el modelo y la serie con que se registró una unidad que nada cita (2026-12-05). Una serie vacía deja
 * la provisional, o le pone una.
 */
public record CorrectClientEquipmentCommand(UUID id, UUID idModelo, String serie) {
}

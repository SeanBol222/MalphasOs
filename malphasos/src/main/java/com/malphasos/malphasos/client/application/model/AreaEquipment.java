package com.malphasos.malphasos.client.application.model;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Cuántos equipos en servicio tiene un área, cuántos de ellos quedaron fuera de servicio en su último
 * servicio (2026-12-06) y cuándo fue el último servicio de alguno.
 */
public record AreaEquipment(UUID idArea, long equipos, long fueraDeServicio, LocalDateTime ultimoServicio) {
}

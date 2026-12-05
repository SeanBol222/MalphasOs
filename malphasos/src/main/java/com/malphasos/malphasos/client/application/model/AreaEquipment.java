package com.malphasos.malphasos.client.application.model;

import java.time.LocalDateTime;
import java.util.UUID;

/** Cuántos equipos en servicio tiene un área y cuándo fue el último servicio de alguno. */
public record AreaEquipment(UUID idArea, long equipos, LocalDateTime ultimoServicio) {
}

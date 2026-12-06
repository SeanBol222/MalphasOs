package com.malphasos.malphasos.equipment.application.ports.output;

import java.util.UUID;

/**
 * Cuántos reportes de servicio tiene una unidad, en cualquier estado (2026-12-05): uno solo impide corregir su
 * modelo y su serie.
 *
 * <p>Los reportes son de {@code report}, que depende de este módulo: <b>la pregunta la declara este módulo y la
 * contesta aquel</b>, como {@link WorkOrderAttendancePort}.
 */
public interface ClientEquipmentReportsPort {

    /** Los reportes de la unidad: borradores, cerrados y retirados. */
    long reportsOf(UUID idEquipoCliente);
}

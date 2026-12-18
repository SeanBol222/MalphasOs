package com.malphasos.malphasos.client.application.ports.output;

import java.util.UUID;

/**
 * Si un área tiene equipos en servicio: lo que cerrarla necesita saber y que es de {@code equipment}
 * (2026-12-18).
 *
 * <p><b>Lo declara este módulo y lo implementa {@code equipment}</b>, que ya dependía de este: la regla es de
 * {@code client} —un área con equipos no se cierra— y el dato es de quien guarda los equipos. Es la misma
 * inversión que {@link ClientEquipmentStatsPort} y que {@code WorkOrderReportsPort}; al revés habría un ciclo.
 */
public interface ServiceAreaEquipmentPort {

    /** Si algún equipo vigente está instalado en el área. Los dados de baja no cuentan. */
    boolean hasActiveEquipment(UUID idAreaServicio);
}

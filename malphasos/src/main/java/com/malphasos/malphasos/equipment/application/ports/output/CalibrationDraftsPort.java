package com.malphasos.malphasos.equipment.application.ports.output;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Cuántos borradores de calibración abiertos con datos tiene cada tipo de equipo (V75, E6): un reporte
 * {@code BORRADOR}, vigente, con algún parámetro en su sección de calibración. Con uno solo, el tipo no entra ni
 * sale de una calibración, ni se retira la que lo calibra: esos borradores citan sus parámetros y sus puntos.
 *
 * <p>Los reportes son de {@code report}, que depende de este módulo: <b>la pregunta la declara este módulo y la
 * contesta aquel</b>, como {@link ClientEquipmentReportsPort}.
 */
public interface CalibrationDraftsPort {

    /** Solo los tipos que tienen alguno: uno sin borradores con datos no aparece. */
    Map<UUID, Integer> openDraftsWithDataByType(Collection<UUID> idsTipoEquipo);
}

package com.malphasos.malphasos.equipment.application.model.clientEquipment;

/**
 * Qué cita a una unidad (2026-12-05): de eso depende si su modelo y su serie se pueden corregir.
 *
 * <p>Cuenta todo lo que tiene una fila que apunta a ella, retirado o no, que es la regla del usuario: «que no
 * aparezca en ninguna otra tabla». Un reporte en borrador cuenta, porque nace al meter el equipo en una orden.
 *
 * @param reportes los reportes de servicio, en cualquier estado
 * @param intervencionesExternas las de la historia adicional, también las retiradas
 * @param foto si tiene foto
 */
public record ClientEquipmentUsage(long reportes, long intervencionesExternas, boolean foto) {

    /** Si nada la cita, y por tanto su modelo y su serie se pueden corregir. */
    public boolean corregible() {
        return reportes == 0 && intervencionesExternas == 0 && !foto;
    }
}

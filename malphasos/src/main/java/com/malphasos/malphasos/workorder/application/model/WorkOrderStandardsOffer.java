package com.malphasos.malphasos.workorder.application.model;

import com.malphasos.malphasos.workorder.domain.workOrderStandards.WorkOrderStandards;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Los patrones de un tipo de equipo en una orden, con los que se pueden elegir: lo que la pantalla necesita para
 * pintar la lista y las casillas con una sola consulta (lote 2 de calibración, 2026-12-10).
 *
 * @param patrones los que la orden lleva para el tipo
 * @param admitidos los que el catálogo admite para ese tipo en esta orden —los de sus verificaciones y, en una de
 *     calibración, los de los parámetros de su plantilla—; entre ellos se elige
 * @param parametros los parámetros de la plantilla del tipo, en su orden, con los patrones que admite cada uno, si el
 *     tipo se calibra en esta orden —una de calibración y la plantilla declarada—; vacía en otro caso (2026-12-11).
 *     Es una lectura: los patrones se siguen eligiendo por tipo
 */
public record WorkOrderStandardsOffer(WorkOrderStandards patrones, Set<UUID> admitidos, List<ParameterOffer> parametros) {

    public WorkOrderStandardsOffer {
        admitidos = Set.copyOf(admitidos);
        parametros = List.copyOf(parametros);
    }

    /**
     * Lo que el catálogo ofrece para un tipo en una orden de un servicio: entre qué patrones se elige y, si el tipo se
     * calibra en ella, sus parámetros con lo que admite cada uno. Sale de leer una sola vez el tipo, su plantilla y los
     * patrones de sus parámetros (2026-12-11).
     *
     * @param admitidos los que el catálogo admite para el tipo en esa orden
     * @param parametros los de la plantilla, en su orden, si el tipo se calibra en esa orden; vacía en otro caso
     */
    public record CatalogOffer(Set<UUID> admitidos, List<ParameterOffer> parametros) {

        public CatalogOffer {
            admitidos = Set.copyOf(admitidos);
            parametros = List.copyOf(parametros);
        }
    }

    /**
     * Un parámetro de la plantilla de calibración del tipo y los patrones que el catálogo admite para él.
     *
     * @param unidad el símbolo de su unidad
     */
    public record ParameterOffer(UUID idParametro, String nombre, UUID idUnidad, String unidad, Set<UUID> admitidos) {

        public ParameterOffer {
            admitidos = Set.copyOf(admitidos);
        }
    }
}

package com.malphasos.malphasos.workorder.application.model;

import com.malphasos.malphasos.workorder.domain.workOrderStandards.WorkOrderStandards;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Los patrones de un tipo de equipo en una orden, con los que se pueden elegir: lo que la pantalla necesita para
 * pintar la lista y las casillas con una sola consulta (lote 2 de calibración, 2026-12-10).
 *
 * <p>Son dos partes que se leen de sitios distintos —lo que la orden lleva, de la orden; lo que se ofrece, del
 * catálogo— y por eso van separadas (2026-12-11): la respuesta de una asignación ya tiene la primera y solo pide la
 * segunda.
 *
 * @param patrones los que la orden lleva para el tipo
 * @param catalogo lo que el catálogo ofrece para ese tipo en esta orden: entre qué patrones se elige y, si el tipo se
 *     calibra en ella, sus parámetros
 */
public record WorkOrderStandardsOffer(WorkOrderStandards patrones, CatalogOffer catalogo) {

    /**
     * Lo que el catálogo ofrece para un tipo en una orden de un servicio: entre qué patrones se elige y, si el tipo se
     * calibra en ella, sus parámetros con lo que admite cada uno. Sale de leer una sola vez el tipo, su plantilla y los
     * patrones de sus parámetros (2026-12-11).
     *
     * @param admitidos los que el catálogo admite para el tipo en esa orden —los de sus verificaciones y, en una de
     *     calibración, los de los parámetros de su plantilla—; entre ellos se elige
     * @param parametros los parámetros de la plantilla del tipo, en su orden, con los patrones que admite cada uno, si
     *     el tipo se calibra en esa orden —una de calibración y la plantilla declarada—; vacía en otro caso. Es una
     *     lectura: los patrones se siguen eligiendo por tipo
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

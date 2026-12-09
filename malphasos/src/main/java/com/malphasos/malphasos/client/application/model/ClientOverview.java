package com.malphasos.malphasos.client.application.model;

import com.malphasos.malphasos.client.domain.client.IdentificationType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Una página del listado de clientes, con lo que tiene cada uno ya contado (2026-12-04).
 *
 * <p>Hasta ese día la pantalla pedía los clientes enteros, las sedes con todas sus áreas, los equipos de
 * cada área y las 1350 ciudades, y lo sumaba ella. Ahora lo cuenta el servidor y manda solo la página.
 *
 * @param total   cuántos clientes cumplen la búsqueda, no cuántos trae la página
 * @param totales lo de todos los clientes activos que se pueden ver, para el encabezado: no cambia con la
 *                búsqueda
 * @param situaciones cuántos clientes hay de cada situación con la búsqueda y los filtros, menos la propia
 *                situación: lo que dice cada recuadro (2026-12-06). Nulo para quien no puede leer equipos
 */
public record ClientOverview(
        List<Row> filas, long total, int pagina, int tamano, Totals totales, Situations situaciones) {

    public ClientOverview {
        filas = List.copyOf(filas);
    }

    /** Sin recuadros: para quien no puede leer equipos. */
    public ClientOverview(List<Row> filas, long total, int pagina, int tamano, Totals totales) {
        this(filas, total, pagina, tamano, totales, null);
    }

    public static ClientOverview empty(ClientOverviewQuery consulta) {
        return new ClientOverview(List.of(), 0, consulta.pagina(), consulta.tamano(),
                new Totals(0, 0, consulta.conEquipos() ? 0L : null),
                consulta.conEquipos() ? new Situations(0, 0, 0, 0) : null);
    }

    /**
     * Un cliente con lo suyo. Sedes y ciudades son las abiertas; los equipos, los que están en servicio en
     * cualquiera de sus áreas, y el último servicio, el más reciente de ellos.
     *
     * @param equipos        nulo para quien no puede leer equipos
     * @param fueraDeServicio cuántos de ellos quedaron fuera de servicio en su último servicio; nulo para
     *                       quien no puede leer equipos (2026-12-06)
     * @param ultimoServicio nulo si ninguno tuvo servicio, o para quien no puede leer equipos
     */
    public record Row(
            UUID id,
            String sigla,
            String razonSocial,
            String documento,
            IdentificationType tipoIdentificacion,
            boolean estadoActivo,
            List<String> ciudades,
            long sedes,
            Long equipos,
            Long fueraDeServicio,
            LocalDateTime ultimoServicio) {

        public Row {
            ciudades = List.copyOf(ciudades);
        }

        public Row conEquipos(long cuantos, long fuera, LocalDateTime ultimo) {
            return new Row(id, sigla, razonSocial, documento, tipoIdentificacion, estadoActivo, ciudades, sedes,
                    cuantos, fuera, ultimo);
        }
    }

    /** Clientes activos, sus sedes abiertas y sus equipos en servicio; equipos nulo sin permiso. */
    public record Totals(long clientes, long sedes, Long equipos) {
    }

    /** Lo que dice cada recuadro: todos y cuántos de cada {@link ClientSituation}. */
    public record Situations(long todos, long fueraDeServicio, long sinServicioUnAnio, long sinEquipos) {
    }
}

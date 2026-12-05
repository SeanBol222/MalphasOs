package com.malphasos.malphasos.person.application.model.overview;

import com.malphasos.malphasos.person.domain.person.PersonType;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Una página del listado de personas, con lo que la pantalla pinta de cada una (2026-12-04).
 *
 * <p>Hasta ese día la pantalla pedía las personas enteras, con sus correos y teléfonos, y los clientes
 * enteros, con sus contactos y supervisores, solo para decir de quién es cada supervisor. Ahora lo arma el
 * servidor y manda solo la página.
 *
 * @param total   cuántas personas cumplen la búsqueda y el tipo, no cuántas trae la página
 * @param porTipo cuántas personas hay de cada tipo, para los botones del filtro: no cambia con la búsqueda
 */
public record PersonOverview(List<Row> filas, long total, int pagina, int tamano, Map<PersonType, Long> porTipo) {

    public PersonOverview {
        filas = List.copyOf(filas);
        EnumMap<PersonType, Long> todos = new EnumMap<>(PersonType.class);
        for (PersonType tipo : PersonType.values()) {
            todos.put(tipo, porTipo == null ? 0L : porTipo.getOrDefault(tipo, 0L));
        }
        porTipo = Collections.unmodifiableMap(todos);
    }

    /**
     * Una persona con lo que el listado dice de ella.
     *
     * @param correo   su correo principal, o el primero activo si no tiene principal; nulo si no tiene
     * @param clientes los clientes que supervisa, por razón social; nulo para quien no puede leer clientes
     */
    public record Row(
            UUID id,
            String cedula,
            String primerNombre,
            String segundoNombre,
            String primerApellido,
            String segundoApellido,
            PersonType tipoPersona,
            boolean estadoActivo,
            String correo,
            List<SupervisedClient> clientes) {

        public Row {
            clientes = clientes == null ? null : List.copyOf(clientes);
        }

        public Row conClientes(List<SupervisedClient> suyos) {
            return new Row(id, cedula, primerNombre, segundoNombre, primerApellido, segundoApellido, tipoPersona,
                    estadoActivo, correo, suyos);
        }
    }
}

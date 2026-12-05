package com.malphasos.malphasos.person.application.model.overview;

import com.malphasos.malphasos.person.domain.person.PersonType;
import java.util.EnumSet;
import java.util.Set;

/**
 * Lo que se le pide al listado de personas: qué buscar, de qué tipos y qué página (2026-12-04).
 *
 * <p>La página empieza en cero y su tamaño se acota a [1, 100], como en los listados de clientes y equipos.
 *
 * @param texto       se busca en el nombre completo, sin distinguir mayúsculas ni tildes, y en la cédula;
 *                    nulo no filtra
 * @param tipos       los tipos que se listan; vacío lista todos
 * @param conClientes si cada fila dice qué clientes supervisa: solo para quien puede leer clientes
 */
public record PersonOverviewQuery(String texto, Set<PersonType> tipos, boolean conClientes, int pagina, int tamano) {

    public static final int TAMANO_POR_DEFECTO = 15;
    public static final int TAMANO_MAXIMO = 100;

    public PersonOverviewQuery {
        texto = texto == null || texto.isBlank() ? null : texto.strip();
        tipos = tipos == null || tipos.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(tipos));
        pagina = Math.max(pagina, 0);
        tamano = Math.clamp(tamano, 1, TAMANO_MAXIMO);
    }
}

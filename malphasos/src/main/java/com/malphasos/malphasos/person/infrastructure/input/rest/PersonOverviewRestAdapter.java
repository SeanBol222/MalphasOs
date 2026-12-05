package com.malphasos.malphasos.person.infrastructure.input.rest;

import com.malphasos.malphasos.person.application.model.overview.PersonOverview;
import com.malphasos.malphasos.person.application.model.overview.PersonOverviewQuery;
import com.malphasos.malphasos.person.application.ports.input.PersonOverviewServicePort;
import com.malphasos.malphasos.person.domain.person.PersonType;
import com.malphasos.malphasos.person.infrastructure.input.model.response.PersonOverviewResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.HashSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * El listado de personas, paginado, buscado y filtrado en el servidor (2026-12-04).
 *
 * <p>Ruta aparte de {@code GET /persons}, que se queda como está: devuelve las personas enteras, con sus
 * correos y teléfonos, y la usan las pantallas que eligen a alguien.
 *
 * <p><b>Los clientes de cada persona salen solo para quien puede leer clientes</b>. La operación exige
 * {@code person.read}; {@code client.read} es la autoridad de quien llama, como en el listado de clientes
 * con los equipos, y no una segunda exigencia de la operación.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/api")
@Tag(name = "PersonOverview", description = "Listado de personas")
public class PersonOverviewRestAdapter {

    static final String LEE_CLIENTES = "client.read";

    private final PersonOverviewServicePort personOverviewServicePort;

    @Operation(summary = "Listar las personas, con su correo y los clientes que supervisan",
            description = "Busca en el nombre completo sin distinguir mayusculas ni tildes, y en la cedula. "
                    + "Ordenadas por nombre.")
    @PreAuthorize("hasAuthority('person.read')")
    @GetMapping("/persons/overview")
    public PersonOverviewResponse list(
            @Parameter(description = "Texto a buscar") @RequestParam(required = false) String q,
            @Parameter(description = "Los tipos que se listan; sin ninguno, todos")
            @RequestParam(required = false) List<PersonType> tipo,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + PersonOverviewQuery.TAMANO_POR_DEFECTO) int tamano,
            Authentication autenticacion) {

        PersonOverview listado = personOverviewServicePort.list(new PersonOverviewQuery(
                q, tipo == null ? null : new HashSet<>(tipo), leeClientes(autenticacion), pagina, tamano));

        return new PersonOverviewResponse(
                listado.filas().stream()
                        .map(fila -> new PersonOverviewResponse.Fila(fila.id(), fila.cedula(), fila.primerNombre(),
                                fila.segundoNombre(), fila.primerApellido(), fila.segundoApellido(),
                                fila.tipoPersona(), fila.estadoActivo(), fila.correo(),
                                fila.clientes() == null ? null : fila.clientes().stream()
                                        .map(c -> new PersonOverviewResponse.Cliente(
                                                c.idCliente(), c.razonSocial(), c.cargo()))
                                        .toList()))
                        .toList(),
                listado.total(),
                listado.pagina(),
                listado.tamano(),
                listado.porTipo());
    }

    private static boolean leeClientes(Authentication autenticacion) {
        return autenticacion != null && autenticacion.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(LEE_CLIENTES::equals);
    }
}

package com.malphasos.malphasos.client.infrastructure.input.rest;

import com.malphasos.malphasos.client.application.model.ClientOverview;
import com.malphasos.malphasos.client.application.model.ClientOverviewQuery;
import com.malphasos.malphasos.client.application.model.ClientSituation;
import com.malphasos.malphasos.client.application.ports.input.ClientOverviewServicePort;
import com.malphasos.malphasos.client.infrastructure.input.model.response.ClientOverviewResponse;
import com.malphasos.malphasos.client.infrastructure.input.security.ReadScopeResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * El listado de clientes, paginado, buscado y contado en el servidor (2026-12-04).
 *
 * <p>Ruta aparte de {@code GET /clients}, que se queda como está: devuelve los clientes enteros, con sus
 * contactos y supervisores, y la usan las pantallas que eligen un cliente.
 *
 * <p><b>Los equipos se cuentan solo para quien puede leerlos.</b> La operación exige {@code client.read}, y
 * el grupo de clientes no tiene siempre {@code equipment.read}: antes la pantalla no pedía el resumen de
 * equipos sin ella, y ahora es el servidor quien no los cuenta. Es la autoridad de quien llama, como el
 * alcance, y no una segunda exigencia de la operación.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/api")
@Tag(name = "ClientOverview", description = "Listado de clientes")
public class ClientOverviewRestAdapter {

    static final String LEE_EQUIPOS = "equipment.read";

    private final ClientOverviewServicePort clientOverviewServicePort;
    private final ReadScopeResolver readScopeResolver;

    @Operation(summary = "Listar los clientes, con sus sedes, ciudades, equipos y ultimo servicio",
            description = "Busca en la razon social, la sigla y el documento sin distinguir mayusculas ni "
                    + "tildes. Ordenados por razon social.")
    @PreAuthorize("hasAuthority('client.read')")
    @GetMapping("/clients/overview")
    public ClientOverviewResponse list(
            @Parameter(description = "Texto a buscar") @RequestParam(required = false) String q,
            @Parameter(description = "true para listar los retirados") @RequestParam(defaultValue = "false")
            boolean retirados,
            @Parameter(description = "Solo los que tienen una sede abierta en esta ciudad")
            @RequestParam(required = false) UUID idCiudad,
            @Parameter(description = "Solo los que supervisa esta persona")
            @RequestParam(required = false) UUID idSupervisor,
            @Parameter(description = "Solo los que estan asi por sus equipos; sin equipment.read no se aplica")
            @RequestParam(required = false) ClientSituation situacion,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + ClientOverviewQuery.TAMANO_POR_DEFECTO) int tamano,
            Authentication autenticacion) {

        ClientOverview listado = clientOverviewServicePort.list(
                new ClientOverviewQuery(q, retirados, leeEquipos(autenticacion), idCiudad, idSupervisor,
                        situacion, pagina, tamano),
                readScopeResolver.scopeFor(autenticacion));

        return new ClientOverviewResponse(
                listado.filas().stream()
                        .map(fila -> new ClientOverviewResponse.Fila(fila.id(), fila.sigla(), fila.razonSocial(),
                                fila.documento(), fila.tipoIdentificacion(), fila.estadoActivo(), fila.ciudades(),
                                fila.sedes(), fila.equipos(), fila.fueraDeServicio(), fila.ultimoServicio()))
                        .toList(),
                listado.total(),
                listado.pagina(),
                listado.tamano(),
                new ClientOverviewResponse.Totales(
                        listado.totales().clientes(), listado.totales().sedes(), listado.totales().equipos()),
                listado.situaciones() == null ? null : new ClientOverviewResponse.Situaciones(
                        listado.situaciones().todos(), listado.situaciones().fueraDeServicio(),
                        listado.situaciones().sinServicioUnAnio(), listado.situaciones().sinEquipos()));
    }

    private static boolean leeEquipos(Authentication autenticacion) {
        return autenticacion != null && autenticacion.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(LEE_EQUIPOS::equals);
    }
}

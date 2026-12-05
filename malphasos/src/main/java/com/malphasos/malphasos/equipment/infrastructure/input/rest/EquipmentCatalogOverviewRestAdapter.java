package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import com.malphasos.malphasos.equipment.application.model.catalog.CatalogCounts;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogEquipmentOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.CatalogModelOverviewQuery;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverview;
import com.malphasos.malphasos.equipment.application.model.catalog.EquipmentTypeOverviewQuery;
import com.malphasos.malphasos.equipment.application.ports.input.EquipmentCatalogOverviewServicePort;
import com.malphasos.malphasos.equipment.infrastructure.input.mapper.EquipmentRestMapper;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.CatalogCountsResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.CatalogEquipmentOverviewResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.CatalogModelOverviewResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.EquipmentTypeOverviewResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Las lecturas del catálogo armadas en el servidor: los listados de tipos, equipos y modelos, y los
 * conteos de las pestañas (2026-12-04).
 *
 * <p>Rutas aparte de {@code GET /equipment-types}, {@code GET /equipments}, {@code GET /models} y de las demás listas, que se quedan como están: las
 * usan las pantallas que eligen un tipo, una marca o un modelo.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/api")
@Tag(name = "EquipmentCatalogOverview", description = "Listados del catalogo")
public class EquipmentCatalogOverviewRestAdapter {

    private final EquipmentCatalogOverviewServicePort equipmentCatalogOverviewServicePort;
    private final EquipmentRestMapper mapper;

    @Operation(summary = "Listar los tipos de equipo, con sus modelos y su protocolo contados",
            description = "Cada palabra buscada tiene que estar en el nombre, la tecnologia o una magnitud que "
                    + "se le verifica, sin distinguir mayusculas ni tildes. Ordenados por nombre.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/equipment-types/overview")
    public EquipmentTypeOverviewResponse listTypes(
            @Parameter(description = "Texto a buscar") @RequestParam(required = false) String q,
            @Parameter(description = "asc, de la A a la Z, o desc") @RequestParam(defaultValue = "asc") String orden,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + EquipmentTypeOverviewQuery.TAMANO_POR_DEFECTO) int tamano) {

        EquipmentTypeOverview listado = equipmentCatalogOverviewServicePort.listTypes(
                new EquipmentTypeOverviewQuery(q, "desc".equalsIgnoreCase(orden), pagina, tamano));

        return new EquipmentTypeOverviewResponse(
                listado.filas().stream()
                        .map(fila -> new EquipmentTypeOverviewResponse.Fila(
                                mapper.toResponse(fila.tipo()), fila.modelos(), fila.pasos(), fila.primerPaso()))
                        .toList(),
                listado.total(),
                listado.pagina(),
                listado.tamano());
    }

    @Operation(summary = "Listar los equipos del catalogo, con el nombre de su tipo y de su marca",
            description = "Cada palabra buscada tiene que estar en el tipo o en la marca, sin distinguir "
                    + "mayusculas ni tildes. Ordenados por tipo y luego por marca.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/equipments/overview")
    public CatalogEquipmentOverviewResponse listEquipments(
            @Parameter(description = "Texto a buscar") @RequestParam(required = false) String q,
            @Parameter(description = "asc, de la A a la Z, o desc") @RequestParam(defaultValue = "asc") String orden,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + CatalogEquipmentOverviewQuery.TAMANO_POR_DEFECTO) int tamano) {

        CatalogEquipmentOverview listado = equipmentCatalogOverviewServicePort.listEquipments(
                new CatalogEquipmentOverviewQuery(q, "desc".equalsIgnoreCase(orden), pagina, tamano));

        return new CatalogEquipmentOverviewResponse(
                listado.filas().stream()
                        .map(fila -> new CatalogEquipmentOverviewResponse.Fila(fila.id(), fila.idTipoEquipo(),
                                fila.tipo(), fila.idMarca(), fila.marca(), fila.estadoActivo()))
                        .toList(),
                listado.total(),
                listado.pagina(),
                listado.tamano());
    }

    @Operation(summary = "Listar los modelos del catalogo, con su tipo, su marca y su fabricante",
            description = "Cada palabra buscada tiene que estar en el nombre, el tipo, la marca, el fabricante o "
                    + "el registro INVIMA, sin distinguir mayusculas ni tildes. Ordenados por nombre.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/models/overview")
    public CatalogModelOverviewResponse listModels(
            @Parameter(description = "Texto a buscar") @RequestParam(required = false) String q,
            @Parameter(description = "asc, de la A a la Z, o desc") @RequestParam(defaultValue = "asc") String orden,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + CatalogModelOverviewQuery.TAMANO_POR_DEFECTO) int tamano) {

        CatalogModelOverview listado = equipmentCatalogOverviewServicePort.listModels(
                new CatalogModelOverviewQuery(q, "desc".equalsIgnoreCase(orden), pagina, tamano));

        return new CatalogModelOverviewResponse(
                listado.filas().stream()
                        .map(fila -> new CatalogModelOverviewResponse.Fila(fila.id(), fila.nombre(), fila.idEquipo(),
                                fila.tipo(), fila.marca(), fila.idFabricante(), fila.fabricante(), fila.invima(),
                                fila.estadoActivo()))
                        .toList(),
                listado.total(),
                listado.pagina(),
                listado.tamano());
    }

    @Operation(summary = "Contar las piezas vigentes del catalogo",
            description = "Tipos, marcas, fabricantes, equipos, modelos, protocolos y patrones, en una consulta.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/catalog/counts")
    public CatalogCountsResponse counts() {
        CatalogCounts cuentas = equipmentCatalogOverviewServicePort.counts();

        return new CatalogCountsResponse(cuentas.tipos(), cuentas.marcas(), cuentas.fabricantes(), cuentas.equipos(),
                cuentas.modelos(), cuentas.protocolos(), cuentas.patrones());
    }
}

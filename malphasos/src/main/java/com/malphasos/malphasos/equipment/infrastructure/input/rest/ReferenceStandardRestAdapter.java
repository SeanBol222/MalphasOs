package com.malphasos.malphasos.equipment.infrastructure.input.rest;

import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.application.ports.input.StandardCertificateServicePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.DeactivateReferenceStandardCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.DeclareStandardUncertaintiesCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.SaveReferenceStandardCommand;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandardSheet;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.DeclareStandardUncertaintiesRequest;
import com.malphasos.malphasos.equipment.infrastructure.input.model.request.ReferenceStandardRequest;
import com.malphasos.malphasos.equipment.infrastructure.input.model.response.ReferenceStandardResponse;
import com.malphasos.malphasos.equipment.infrastructure.input.security.CertificateVisibility;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API del catálogo de equipos patrón (2026-10-14). Con las autoridades de equipos, como los protocolos:
 * quien administra el catálogo de equipos administra también los patrones con los que se verifican.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/api/reference-standards")
@Tag(name = "ReferenceStandard", description = "Catalogo de equipos patron")
public class ReferenceStandardRestAdapter {

    private final ReferenceStandardServicePort referenceStandardServicePort;
    private final StandardCertificateServicePort standardCertificateServicePort;
    private final CertificateVisibility certificateVisibility;

    @Operation(summary = "Listar los equipos patron", description = "Vigentes y retirados, por nombre.")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping
    public List<ReferenceStandardResponse> getAll(Authentication autenticacion) {
        List<ReferenceStandard> patrones = referenceStandardServicePort.findAll();

        return ReferenceStandardResponse.fromList(patrones, certificateVisibility.puedeVer(autenticacion)
                ? standardCertificateServicePort.certificatesOf(patrones)
                : Map.of());
    }

    @Operation(summary = "Obtener un equipo patron por su identificador")
    @PreAuthorize("hasAuthority('equipment.read')")
    @GetMapping("/{id}")
    public ReferenceStandardResponse getById(@PathVariable UUID id, Authentication autenticacion) {
        return respuesta(referenceStandardServicePort.findById(id), autenticacion);
    }

    @Operation(summary = "Registrar un equipo patron",
            description = "La serie no puede repetir la de otro vigente: 409.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @PostMapping
    public ResponseEntity<ReferenceStandardResponse> create(
            @Valid @RequestBody ReferenceStandardRequest request, Authentication autenticacion) {
        return ResponseEntity.status(HttpStatus.CREATED).body(respuesta(
                referenceStandardServicePort.create(comando(null, request)), autenticacion));
    }

    @Operation(summary = "Corregir un equipo patron o renovar su certificado",
            description = "Los reportes que ya lo usaron no cambian: copiaron lo que tenia ese dia. Si cambia el"
                    + " numero del certificado, el que sale pasa a certificadosAnteriores con su PDF, y el patron"
                    + " queda sin PDF (V77).")
    @PreAuthorize("hasAuthority('equipment.write')")
    @PatchMapping("/{id}")
    public ReferenceStandardResponse update(
            @PathVariable UUID id, @Valid @RequestBody ReferenceStandardRequest request, Authentication autenticacion) {
        return respuesta(referenceStandardServicePort.update(comando(id, request)), autenticacion);
    }

    @Operation(summary = "Declarar las incertidumbres de su certificado",
            description = "La lista entera, una por unidad: lo que se envia es lo que queda, y vacia las quita"
                    + " todas. Cambiar el numero del certificado, con PATCH del patron, las borra.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @PatchMapping("/{id}/uncertainties")
    public ReferenceStandardResponse declareUncertainties(
            @PathVariable UUID id, @Valid @RequestBody DeclareStandardUncertaintiesRequest request,
            Authentication autenticacion) {
        return respuesta(referenceStandardServicePort.declareUncertainties(
                new DeclareStandardUncertaintiesCommand(id, request.toUncertainties())), autenticacion);
    }

    @Operation(summary = "Retirar un equipo patron", description = "No lo borra: deja de poder elegirse.")
    @PreAuthorize("hasAuthority('equipment.write')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable UUID id) {
        referenceStandardServicePort.deactivate(new DeactivateReferenceStandardCommand(id));
    }

    /**
     * Con su PDF y sus certificados anteriores (V77), si quien llama puede verlos; si no, sin ellos y sin consultarlos.
     */
    private ReferenceStandardResponse respuesta(ReferenceStandard patron, Authentication autenticacion) {
        return ReferenceStandardResponse.from(patron, certificateVisibility.puedeVer(autenticacion)
                ? standardCertificateServicePort.certificatesOf(List.of(patron)).get(patron.getId())
                : null);
    }

    private static SaveReferenceStandardCommand comando(UUID id, ReferenceStandardRequest request) {
        return new SaveReferenceStandardCommand(id, request.nombre(), request.marca(), request.serie(),
                request.certificado(), request.vencimientoCertificado(),
                new ReferenceStandardSheet(request.modelo(), request.codigoInterno(), request.rango(),
                        request.resolucion(), request.fechaCalibracion(), request.empresaCalibradora()));
    }
}
